# Navigation refactor — making the legacy screens behave like Telegram

Scope: navigation and screen lifecycle only. No visual redesign, no business
logic, no new dependency. The application keeps its existing screens and
services; it adopts Telegram's navigation *model*.

## 1. What the legacy app actually did (measured)

| Fact | Value | Consequence |
|---|---|---|
| Activities | **41** | screens are activities, not fragments |
| `launchMode="singleTask"` | **8** (`StartMainActivityWrapper`, `MainActivity`, `CallingActivity`, `CallingWaitingActivity`, `SetPasswordActivity`, `CheckPasswordActivity`, `ShareActivity`, `AudioRoundtripActivity`) | correct for calls/launcher, kept |
| `configChanges` on activities | **35** | screens are not recreated on rotation (legacy state preservation hack) |
| `startActivity(...)` call sites | **95** | navigation is ad-hoc, no central policy |
| `overridePendingTransition` | **0** | every screen change used the platform default; detail screens felt like reloads |
| `onBackPressed` overrides | **8** | inconsistent back semantics |
| `finish()` calls | **18** | scattered |

Chat screens (`MessageListActivity`, `GroupMessageListActivity`,
`ConferenceMessageListActivity`) are **not** `singleTask`, so they already stack
correctly in one task — that part of the Telegram model was already right.

## 2. Inconsistencies found

1. **Root back destroyed the app.** `MainActivity.onBackPressed()` called
   `super`, i.e. `finish()`. Pressing back on the chat list killed the activity
   (and the next launch rebuilt everything), unlike every mainstream messenger.
2. **No up-arrow on chat screens.** All three chat activities call
   `setSupportActionBar(toolbar)` but never enable home-as-up, so the only way
   back was the system button. Telegram always shows the arrow.
3. **Up ≠ back.** There was no shared path at all; any future up-arrow would
   have bypassed drawer/selection handling.
4. **Back during message selection closed the chat** instead of leaving the
   selection (Telegram/WhatsApp cancel the selection first).
5. **No transition consistency.** Zero `overridePendingTransition`, no window
   animation style: pushes and pops looked identical and abrupt.

## 3. Telegram navigation model applied

* The **task is the back stack**. Detail screens are pushed on top of the root
  and popped by back; the root is never destroyed while the user is inside a
  detail screen (so list state survives).
* **Back at the root backgrounds the task** instead of finishing it
  (`moveTaskToBack`), exactly like Telegram's chat list.
* **Up arrow == system back**, always, by calling the same code path.
* **Back first dismisses transient UI**: drawer, then message selection, then
  the screen.
* **Push slides right→left, pop slides left→right**, 200–250 ms, with a slight
  fade on the outgoing screen.

## 4. Implemented changes

| File | Change |
|---|---|
| `MainActivity.java` | root back: drawer open → close; otherwise `moveTaskToBack(true)` (annotated `@SuppressLint("MissingSuperCall")` with the reason) |
| `MessageListActivity.java` | up arrow enabled; `onOptionsItemSelected(home)` → `onBackPressed()`; new `onBackPressed()` that finishes the action mode (message selection) before closing |
| `GroupMessageListActivity.java` | up arrow enabled; `onOptionsItemSelected(home)` → `onBackPressed()` (which already closes the group drawer first) |
| `ConferenceMessageListActivity.java` | same as group chat |
| `values/anim_styles.xml` (new), `res/anim/trifa_slide_*.xml` (new) | `Animation.Trifa.Activity`: open enter/exit and close enter/exit |
| `values/styles.xml`, `values/themes_suite.xml` | `android:windowAnimationStyle` on `AppTheme` and `Theme.Trifa.Material`, so every screen uses the same push/pop transition |

Why the animations are local files: `@android:anim/slide_in_right` and friends
are **private** framework resources (AAPT rejects them), so four small
`<set>` animations are shipped instead — framework interpolators only, no
dependency, API 21 safe.

## 5. Verification (executed on the API 34 emulator)

| Step | Observed |
|---|---|
| Open app | `MainActivity` `ActivityRecord{8ee645a}` in task `t138` |
| Tap a contact | `MessageListActivity` `ActivityRecord{40b6a88}` — **same task `t138`** (pushed, not a new task) |
| Tap the new up arrow | back to `MainActivity` `ActivityRecord{8ee645a}` — **same instance**, list not recreated |
| Press back at root | launcher is on top, app **pid 7052 still alive**, task `t138` retained → backgrounded, not destroyed |
| Relaunch from launcher | `MainActivity` `ActivityRecord{8ee645a}` again — instant resume, no reload |
| Logcat | **0** fatal exceptions across the whole sequence |

This is the Telegram behaviour: the stack and the screen state survive leaving
the app, and returning is instant.

## 6. Deliberately not changed

| Item | Reason |
|---|---|
| Notification tap opens the root, not the chat (`StartMainActivityWrapper` + `CLEAR_TOP`) | Telegram opens the chat; changing it touches read-state and notification bookkeeping — a separate, testable slice |
| `singleTask` on calls, password, share, launcher | intentional; these must not stack |
| Predictive back (Android 14 animation API) | requires `targetSdk 34`, which is a separate behaviour change |
| Fragment transaction stack | the root uses a drawer + one fragment; there is no fragment back stack to preserve |
| Deep links (`tox:` handled by `ShareActivity`) | unchanged, still works |

## 7. Compatibility

* No dependency added; only framework animations and two overridden methods.
* `minSdk 21` unchanged; lint reports **0 `NewApi`** and the project total stays
  at **2 410** issues (no new warnings).
* No business logic, API integration or data structure touched; only lifecycle
  entry points.
