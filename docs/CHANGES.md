# Implemented changes

Base: `zoff99/ToxAndroidRefImpl` @ `9749c06`. Everything below was applied to
the working tree, built and (where stated) verified on an API 34 emulator.

## 1. Build / toolchain (was: build impossible with installed components)

| File | Change | Why |
|---|---|---|
| `app/build.gradle` | `ndkVersion` 20.1.5948944 → 27.0.11718014 | NDK 20 is not installed; AGP would download ~1 GB or fail |
| `native-audio-jni/build.gradle` | NDK 23.2.8568313 → 27.0.11718014, compileSdk 32 → 34, minSdk 19 → 21, buildTools 34.0.0 | NDK 27 rejects `minSdk < 21`; SDK 29/32 downloads stalled |
| `loggingstdout/build.gradle` | NDK 23.2.8568313 → 27.0.11718014, compileSdk 29 → 34, minSdk 19 → 21 | same |
| `native-audio-jni/src/main/cpp/native-audio-jni.c` | four `#pragma GCC diagnostic ignored` in the existing push/pop block around the vendored `miniaudio.h` include (`-Wswitch-default`, `-Wreserved-identifier`, `-Wcast-function-type-strict`, `-Wunsafe-buffer-usage`) | clang 18 (NDK 27) added these diagnostics; the file keeps `-Weverything -Werror` for its own code, only the third-party header is exempted. `CMakeLists.txt` stays untouched |
| `app/src/main/java/.../geo/*`, `app/src/main/res/*` | BOM-free UTF-8 writes | PowerShell `Set-Content -Encoding UTF8` had injected a BOM that broke Groovy parsing |

Not changed on purpose: `targetSdkVersion 33`. Raising it to 34 changes runtime
behaviour of the whole legacy app (foreground service and permission rules) and
needs a dedicated test pass; it is listed as an outstanding item.

## 2. New module `:geoloc` (protocol / policy / state, unit tested)

* `GeoPosition.kt` — immutable fix, coordinate and accuracy validation.
* `GeoPacketCodec.kt` — ToLoShare wire format (packet id 183), v0/v1/v2 decode,
  v2 encode, strict bounds, sanitised provider, never throws on remote input.
* `FriendLocationStore.kt` — synchronised last-fix + bounded trail (512 points),
  out-of-order and duplicate rejection, packet-age tracking.
* `GeoSharePolicy.kt` — consent interface + in-memory and SharedPreferences
  implementations.
* `src/test/**` — 32 JVM tests (17 codec, 9 store, 6 policy), incl. fuzzing of
  2 000 random packets and every truncation of a valid packet.

## 2b. New module `:fileshare` (auto-accept policy, unit tested)

* `FileAutoAcceptPolicy.kt` — pure implementation of the image / video /
  anything ladder with inclusive limits; unknown sizes are rejected.
* `src/test/**` — 15 JVM tests covering boundaries, rule order, disabled rules,
  case-insensitive mime matching, unknown mime/size and the 1024 conversion.

## 3. App integration

| File | Purpose |
|---|---|
| `app/src/main/java/.../geo/GeoShareEngine.kt` | only bridge to the Tox JNI statics; receive/send; fail-soft pubkey lookups |
| `app/src/main/java/.../geo/LocationShareService.kt` | foreground service (`location`), 5 s / 5 m updates, self-stop on consent revocation |
| `app/src/main/java/.../MapActivity.kt` | live map, own + friend markers, privacy status card, per-contact share sheet, permission flow, night tile filter |
| `app/src/main/java/.../RelayStatusActivity.kt` | read only ToxProxy relay state |
| `res/layout/activity_map.xml`, `activity_relay_status.xml` | screen scaffolds |
| `res/values/themes_suite.xml` | `Theme.Trifa.Material` (Material Components under a DayNight parent, brand colours kept) |
| `res/drawable/ic_stat_location.xml`, `ic_geo_pin_me.xml`, `ic_geo_pin_friend.xml`, `ic_geo_share.xml`, `ic_geo_my_location.xml` | notification + map icons |
| `res/values/strings.xml` | new strings/plurals (English; other locales fall back) |
| `AndroidManifest.xml` | `ACCESS_COARSE/FINE_LOCATION`, `FOREGROUND_SERVICE_LOCATION`, service with `foregroundServiceType="location"`, two non-exported activities with the new theme |

## 4. MainActivity (legacy UI)

* Lossless packet callback now dispatches packet id 183 to
  `GeoShareEngine.onFriendLosslessPacket(...)` (previously only ToxProxy control
  packets were handled).
* Drawer: two new entries ("Live location", "Relay (ToxProxy)").
* **Navigation fix:** click handling switched from hardcoded row `position == N`
  to the stable drawer `identifier`. Positions shifted whenever an entry was
  added, which silently opened the wrong screen.

## 5. Bug fix + refactor in existing code (file sharing)

* `HelperFiletransfer.check_auto_accept_incoming_filetransfer(...)` — the
  three-rule ladder (image / video / anything) was inlined three times together
  with the JNI and DB side effects, and used `* 1014 *` instead of `* 1024 *`
  (present identically in TRIfA, ToLoShare and ToFShare).
  The decision is now a pure, tested component (`:fileshare`
  `FileAutoAcceptPolicy`, 15 tests); the method delegates, checks the transfer
  state once, logs the reason, and performs the accept side effects once.
  Behaviour note: the typo is fixed, and a transfer that is already running or
  was paused by the user is no longer re-accepted by the follow-up rule.

## 6. Security hardening of the encrypted-VFS provider
* `AndroidManifest.xml` — `IOCipherContentProvider` (`…ext1_fileprovider`) was
  `exported="true"`; it is now `exported="false"` while keeping
  `grantUriPermissions="true"`. The app only ever hands out per-URI read grants
  (`FLAG_GRANT_READ_URI_PERMISSION`, already used in `HelperFiletransfer` and
  `DocumentExporter`), which keep working for a non-exported provider.
  Verified on device as uid 2000: `SecurityException: … not exported from UID 10197`.

## 7. MainActivity refactor (behaviour preserving, minSdk 21 kept)

`MainActivity` was 11 111 lines. The refactor is deliberately staged so every
step can be compiled and checked on a device:

* **`onCreate()` 1 440 → 1 101 lines.** Three contiguous, self contained blocks
  moved into named private methods with the same statements, the same order and
  no logic change: `setup_top_banners()`, `setup_status_spinner()`,
  `setup_main_drawer(Toolbar)`. Only `toolbar` is passed in (a local of
  `onCreate`); everything else those blocks touch are fields.
* **Dead code removed:** `safe_string_XX(byte[])` (28 lines, never called, and it
  logged raw message bytes to logcat) and `clamp(int)` (3 lines, never called).
* **`getRandomString(int)` moved to `TrifaTextUtils`** (new, Android free class)
  together with the `ALLOWED_CHARACTERS` alphabet; `MainActivity` keeps a one
  line delegator so both existing call sites are untouched.
* **`:app` now has JVM tests**: `TrifaTextUtilsTest` (6 tests) with
  `:app:testDebugUnitTest`, which previously reported `NO-SOURCE`.

Why this stays compatible with old phones:

* `minSdk` remains 21 and the extracted code uses nothing newer than 21
  (`java.util.Random`, `StringBuilder`, `String`). Lint reports **0 `NewApi`
  issues** at minSdk 21 after the change.
* No `native` method and no `android_tox_*` JNI callback was moved or renamed:
  the prebuilt `libjni-c-toxcore.so` binds them by name to this class, so they
  must stay. That is exactly why the refactor targets the non JNI surface.
* Every moved helper keeps its original signature (delegator), so none of the
  ~200 other classes had to be edited.
* Verified on an API 34 emulator: main screen renders, `spinner_own_status` is
  present, the drawer lists every entry and routes "Live location" correctly,
  the map screen still opens, no fatal exceptions.
## 8. UI/UX redesign (design tokens + contact list + live location)

Full audit, journey maps and roadmap: `docs/UX_AUDIT.md`.

* **Design tokens** (`res/values/ux_dimens.xml`): 4dp spacing scale, card/chip
  radii, avatar/status-dot/touch-target/row sizes. The legacy UI hardcodes
  277 `textSize`, 1 911 `dp` and 43 colour literals; touched screens now use
  tokens so the scale can change in one place.
* **Contact row redesigned** (`layout/friend_list_entry.xml`): 60→56dp avatar
  with a 2dp border, 4/2dp → 8/4dp margins, 6dp → 8/12dp padding, 76dp minimum
  height, single-line name/status with ellipsis, 22dp unread badge at 11sp,
  decorative dots hidden from TalkBack, ripple + corner-mask card background
  (`drawable/list_card_bg.xml`, API 21 safe), RTL attributes and `tools:text`.
* **Live location card compacted** (`layout/activity_map.xml`): the action moved
  into a single header row (icon + state + `MANAGE`) and the copy was shortened
  from three lines to two; measured height ≈310px → **268px (97dp)**. Both FABs
  were re-tinted so primary (share) uses the brand primary and secondary
  (re-center) uses the surface colour.
* **Verification**: build passed; installed on the API 34 emulator; view-hierarchy
  measurements confirm avatar 154px (56dp) and row 228px; map screen captured
  before/after. Lint: 2 440 → **2 409**, 0 `NewApi`, 0 findings in touched files.
  The contact list and chat screens capture as a black frame on this emulator,
  so their redesign is verified structurally, not visually.
## 9. Remaining UX/quality fixes (this pass)

* **Chat input rebuilt** (`layout/activity_message_list.xml`): the bare text view
  became a rounded field (`drawable/chat_input_bg.xml`) with a hint, 19sp → 16sp,
  and the three icon buttons grew from 40dp to the 48dp touch target with
  `contentDescription` labels. The legacy Holo send icon was replaced by a
  Material vector (`drawable/ic_send_24.xml`). Measured on device: all four
  controls are 132 px (48dp) at density 440 and the labels are present.
* **Unread badge is announced** (`FriendListHolder.java`): `contentDescription`
  is set per row ("N unread messages", "More than 99 unread messages").
* **Dead layout deleted** (`layout/activity_imageviewer.xml`): referenced a class
  that is not a dependency and was never inflated; lint `MissingClass` is now 0.
* **Linker flag fixed** (`app/src/main/cpp/CMakeLists.txt`):
  `-Wl,-z,max-page-size=16384` moved from `CMAKE_C_FLAGS` to
  `CMAKE_SHARED_LINKER_FLAGS`; the per-file "linker input unused" warnings are
  gone and the 16 KB page-size intent is preserved for Android 15.

Deliberately **not** changed in this pass, with reasons:

| Item | Why not |
|---|---|
| Top-bar health chips (UX‑08) | Requires restructuring `MainActivity`/fragment wiring; no instrumentation tests to prove no regression |
| Contact-list empty state (UX‑10) | Needs adapter/fragment changes plus a designed empty state, next slice |
| Chat bubbles / date separators (rest of UX‑09) | Same screen as the input bar; separate layout family, needs its own verification round |
| Static leaks (F‑03), god class (F‑02) | 1 543 static fields across ~200 files; staged work, not a single change |
| `targetSdk 34` (F‑12) | Changes foreground-service and permission behaviour app-wide; needs a dedicated regression pass |
| R8/minify + stripped libs (F‑10, F‑21) | Release-build strategy; needs crash-symbol and regression validation |
| Exported receivers (F‑15), broad permissions (F‑16) | Each is feature-bound (external trigger broadcasts, call overlay, keyguard) |
| Witness verification gap (F‑07) | Upstream plugin limitation; fixing it means changing the verification tool itself |
| New strings translation (F‑17) | 6 new English keys; translating 32 locales is a content task, tracked by lint |
## 10. Navigation refactor (Telegram-like screen behaviour)

Details and the before/after measurements: `docs/NAVIGATION.md`.

* **Root back backgrounds instead of destroying** (`MainActivity.java`): drawer
  open → close; otherwise `moveTaskToBack(true)`. The task, the list scroll
  position and the running Tox service survive; re-entering the app is instant.
* **Up arrow added to all three chat screens** (`MessageListActivity`,
  `GroupMessageListActivity`, `ConferenceMessageListActivity`) and wired to the
  **same path as system back**, so the two can never diverge again.
* **Back cancels message selection before closing the chat**
  (`MessageListActivity.onBackPressed`), matching Telegram/WhatsApp.
* **Consistent push/pop transitions** (`values/anim_styles.xml`,
  `res/anim/trifa_slide_*.xml`, applied via `android:windowAnimationStyle` in
  `AppTheme` and `Theme.Trifa.Material`): 250 ms slide, reverse on back. The
  platform slide animations are private resources, so they are defined locally;
  no dependency, API 21 safe.
* Verified on device: chat pushes into the **same task**; up-arrow returns to the
  **same `MainActivity` instance**; back at root leaves the **same pid** running
  with the task intact; relaunch resumes the **same instance**; 0 fatal
  exceptions. Lint stays at 2 410, 0 `NewApi`.