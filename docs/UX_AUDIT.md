# UX audit, journey maps and design system — TRIfA-Suite

Scope: the product tree in `android-refimpl-app` (73 layouts, 32 locales), with
emphasis on the surfaces a user actually lives in: contact list, chat, live
location, relay status.

Method: heuristic evaluation (Nielsen + Android accessibility), evidence from
layout sources, `lint` results, view-hierarchy measurements and screenshots of
the running app on an API 34 emulator (density 440). Where a screenshot could
not be produced, that is stated instead of being replaced by a guess.

## 1. Product UX principles

1. **Privacy is the product.** Consent must be visible, revocable and never
   implied. Every location state must be readable in one sentence.
2. **Clarity over decoration.** One primary action per screen; status is shown,
   not hidden behind menus.
3. **Offline-first honesty.** When the network or a peer is down, say so plainly
   instead of showing a stale "online".
4. **Old devices matter.** Everything must stay usable at 360dp width, on
   Android 5, at 1x density, with TalkBack.

## 2. Heuristic findings

| ID | Finding | Evidence | Severity | Status |
|---|---|---|---|---|
| UX‑01 | No design tokens: sizes/colours are literals everywhere, so screens drift | **277** literal `textSize`, **1 911** literal `dp` values, **43** literal `textColor` values across 73 layouts; mixed `dp`/`dip`, `fill_parent` | P2 | **Fixed for touched screens** — `values/ux_dimens.xml` (4dp grid, radii, component sizes) |
| UX‑02 | Contact row had cramped density and a 60dp avatar with a 4dp border | `friend_list_entry.xml`: 4/2dp margins, 6dp padding, 60dp avatar | P2 | **Fixed** — 8/4dp margins, 8–12dp padding, 56dp avatar + 2dp border, 76dp row |
| UX‑03 | Row had no touch feedback | card background was a plain `<shape>` | P2 | **Fixed** — ripple + corner mask (`list_card_bg.xml`, API 21 safe) |
| UX‑04 | Decorative icons exposed to TalkBack (noise) | status dot, relay dot, notification dot had no `contentDescription` | P2 | **Fixed** — `importantForAccessibility="no"` + `contentDescription="@null"` |
| UX‑05 | Unread badge had no accessible label (colour + number only) | `f_unread_count` (22dp, 11sp) | P3 | **Fixed** — `FriendListHolder` sets `contentDescription` (`N unread messages`, and "More than 99" for the `+` state) |
| UX‑06 | Location status card covered ~1/3 of the map and put the action on its own row | screenshot `shots/ux/01…`; card ≈ 310px tall | P2 | **Fixed** — header row (icon + state + action) + body; card now **97dp** |
| UX‑07 | Map FABs both used the pink accent, so primary/secondary were indistinguishable | screenshot | P2 | **Fixed** — primary = brand primary, secondary = surface with on-surface icon |
| UX‑08 | Two of the three top-bar health chips duplicate information already in the drawer/profile ("internet" + "tox") | `activity_main.xml` ids `internet_conn_*`, `tox_health_*`, `tox_gc_health_*` | P2 | Open — restructuring needs Java changes |
| UX‑09 | Chat input area and bubbles use legacy spacing; no empty-state guidance for a fresh chat | `activity_message_list.xml`, `message_list_*_compact.xml` | P2 | **Partially fixed** — input bar rebuilt (48dp targets, rounded field, 16sp, Material send icon, labels); bubbles/date separators still open |
| UX‑10 | No empty state on the contact list when there are no contacts | `FriendListFragment` has no `setEmptyView` | P2 | Open — next slice |
| UX‑11 | Many small text sizes | lint `SmallSp` ×35 (11sp and below) | P3 | Partially: chips stay 11sp (dense metadata), body text raised to 12–15sp |
| UX‑12 | Accessibility debt across legacy screens | lint: `ContentDescription` ×131, `HardcodedText` ×185, `ClickableViewAccessibility` ×64 | P1 | Open — legacy-wide, tracked in AUDIT.md F‑13 |

## 3. Journey maps (as-is → to-be)

### J1 — First run
| Stage | What the user does | Friction (as-is) | Change |
|---|---|---|---|
| Install → open | waits through splash + password screen | "There is NO recovery option!" in caps, no explanation of what the password protects | Copy rewrite recommended (open) |
| Profile | sees main screen with empty list | no onboarding, no explanation of Tox addresses | Empty state + "add contact" CTA (open) |
| Share | — | — | — |

### J2 — Chat with a contact
| Stage | Friction | Change |
|---|---|---|
| Tap row | row feedback absent (UX‑03) | ripple added |
| Read messages | mixed type scale between incoming/outgoing | next slice (UX‑09) |
| Send | input bar density | next slice |

### J3 — Share live location (the new feature)
| Stage | Friction | Change |
|---|---|---|
| Open "Live location" | none — one drawer entry | — |
| Understand state | before: 3-line paragraph + big button row, map obscured | **one header row** with icon + "Sharing with 1 contact" + MANAGE; body is 2 lines (UX‑06) |
| Choose contacts | sheet lists contacts with switches, labelled "Share my location with X" | already good |
| Stop | notification action + MANAGE → "Stop sharing with everyone" | already good |

### J4 — Receive a file
| Stage | Friction | Change |
|---|---|---|
| Notification → chat | auto-accept rules decide silently | reason is now logged with mime/size (support) |
| Trust | no visible "why was this accepted" | open — surface reason in the message row |

### J5 — Pair a relay (ToxProxy)
| Stage | Friction | Change |
|---|---|---|
| Discover | after the fact, users cannot tell whether a relay is paired | **new status screen**: paired key, reachability, push URL presence, how-to |
| Understand | — | read-only by design: pairing changes the security model, so it stays an explicit action |

## 4. Design system v1

**Spacing** — 4dp grid: `ux_space_xs/s/m/l/xl` = 4/8/12/16/24dp.
**Radii** — card 12dp, chip 8dp.
**Components** — avatar 56dp (+2dp border), status dot 16dp, touch target 48dp, contact row ≥76dp.
**Type (as implemented)**
| Role | Size | Weight | Colour |
|---|---|---|---|
| Contact name | 16sp | bold | `?android:attr/textColorPrimary` |
| Contact status | 13sp | regular | `?android:attr/textColorSecondary` |
| Metadata chip | 11sp | monospace | `@color/list_chip_text` (day/night pair) |
| Screen title | 20sp | — | toolbar |
| Status card title | 15sp | bold | theme |
| Status card body | 12sp | regular | theme |

Colour: brand primary `#3F51B5` (`@color/colorPrimary`) for primary actions and
top bars; surfaces from the theme (`list_card_bg` = `#F2F2F2` day / `#1E1E1E`
night); accent pink reserved for legacy call UI, **not** used for primary actions
on new screens.

## 5. What shipped in this pass

| File | Change | Measured result |
|---|---|---|
| `values/ux_dimens.xml` (new) | token scale | used by the redesigned row and map card |
| `drawable/list_card_bg.xml` | shape → ripple + corner mask | touch feedback, same day/night colour |
| `layout/friend_list_entry.xml` | density, typography, a11y, badge | avatar 165→154px, row ≥209px (76dp), paddings 6→8/12dp |
| `layout/activity_map.xml` | card restructured to header row + body; FABs re-tinted | card ≈310→**268px (97dp)**; FAB 154px (56dp) |
| `values/strings.xml` | location copy shortened 3→2 lines | card height, faster scanning |
| `layout/activity_message_list.xml` + `drawable/chat_input_bg.xml`, `ic_send_24.xml` | chat input rebuilt: rounded field with hint, 19→16sp, 40→48dp buttons, Material send icon, content descriptions | all four controls measure **132 px (48dp)**; labels present in the view hierarchy |
| `FriendListHolder.java` | unread badge announces "N unread messages" | accessibility label verified in source; no runtime TalkBack pass |
| `friend_list_entry.xml`, `activity_map.xml` | RTL-safe attributes (`start`/`end`, `toEndOf`, `alignParentEnd`), `tools:text` instead of sample `android:text` | lint issues in touched files: **26 → 0** |

## 6. Roadmap (next slices, in order)

1. **Chat bubbles and date separators** (rest of UX‑09): bubble spacing, timestamps,
   empty-chat state. The input bar is done.
2. **Contact list empty state** (UX‑10).
3. **Top bar simplification** (UX‑08): collapse the three health chips into one
   state line with a tap-to-expand diagnostics sheet.
4. **Type scale migration** (UX‑11): replace literal `textSize` with text
   appearances screen by screen, starting with chat.
5. **Legacy accessibility sweep** (UX‑12): content descriptions, 48dp targets,
   contrast — mechanical, script-assisted, verifiable with lint.

## 7. Verification & limits

* Lint: project total **2 440 → 2 410**; the +6 `MissingTranslation` entries are the new English strings awaiting translation (a content task across 32 locales), while `MissingClass` and the RTL findings in touched files went to **0**. **0 `NewApi`** at minSdk 21.\n* Build hygiene: `-Wl,-z,max-page-size=16384` moved from compile flags to `CMAKE_SHARED_LINKER_FLAGS`; the "linker input unused" warnings are gone.
* Build: `:app:assembleDebug` **PASSED**; app installed and launched on the
  emulator, `MapActivity` and `MainActivity` both reachable, no fatal exceptions.
* View hierarchy measurements (density 440): avatar **154×154 px** (56dp), row
  **228 px** (83dp, min 76dp), card **268 px**, FAB **154 px**.
* Visual proof exists for the map screen before/after (`shots/ux/11…`, `12…`).
* **Not verified visually:** the contact list and chat screens capture as a
  black frame on this emulator (the same PNG hash for every attempt), although
  the view hierarchy is correct. Their redesign is therefore verified
  structurally (bounds/ids) and by code review, not by screenshot. This is an
  environment limitation, not a claim of visual correctness.
* No user testing was possible; all severities are expert judgement.
