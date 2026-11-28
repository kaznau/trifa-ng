# TRIfA-ng

**A redesigned fork of [TRIfA](https://github.com/zoff99/ToxAndroidRefImpl), the Tox messenger for Android.**

TRIfA-ng keeps TRIfA's engine as it is: c-toxcore, end-to-end encryption, encrypted local storage, and no servers or accounts. On top of that it adds a new interface, location sharing inside chats, and a set of security, performance and build fixes.

> TRIfA-ng is an unofficial fork. It is not affiliated with or endorsed by the TRIfA author. Please report problems with this fork here, not upstream.

[![License: GPL v3](https://img.shields.io/badge/License-GPL%20v3-blue.svg)](LICENSE-GPLv3)

| | |
|---|---|
| App ID | `com.kaznau.trifang` |
| Based on | TRIfA 1.0.319, upstream commit `9749c06` |
| Android | 5.0 or newer (minSdk 21), targetSdk 33 |
| Protocol | Tox, fully compatible with TRIfA, qTox, uTox, Toxic and other Tox clients |

<p align="center">
  <img src="docs/screenshots/01_contacts.png" width="19%" alt="Contact list">
  <img src="docs/screenshots/02_chat.png" width="19%" alt="Group chat with message bubbles and read ticks">
  <img src="docs/screenshots/03_chat_dark.png" width="19%" alt="Group chat in dark mode">
  <img src="docs/screenshots/04_call.png" width="19%" alt="Incoming call screen">
  <img src="docs/screenshots/05_live_location.jpg" width="19%" alt="Live location map">
</p>
<p align="center"><sub>Contacts · chat · dark mode · incoming call · live location. Screenshots from an Android 14 emulator with a test profile; the map position is simulated.</sub></p>

---

## Download

Get the signed APK from the [latest release](../../releases/latest).

Before installing, you can check that the APK was signed by this project. Its signing certificate's SHA-256 fingerprint is:

```
80:FE:62:E2:35:FC:F2:A5:42:0A:C8:BC:0B:CC:D2:73:96:69:A8:C5:5E:1F:18:6E:76:B8:3E:B0:1A:57:EA:2F
```

Check it with `apksigner verify --print-certs trifa-ng-<version>.apk`, or with an app such as AppVerifier. Every TRIfA-ng release is signed with this same key. If an APK shows a different fingerprint, don't install it.

TRIfA-ng installs next to TRIfA and doesn't replace it. See [Differences from TRIfA](#differences-from-trifa).

---

## Contents

- [What's new](#whats-new)
  - [A redesigned interface](#a-redesigned-interface)
  - [Chats](#chats)
  - [Calls](#calls)
  - [Location in chats](#location-in-chats)
  - [Navigation](#navigation)
  - [Security, performance and fixes](#security-performance-and-fixes)
- [Differences from TRIfA](#differences-from-trifa)
- [Privacy notes](#privacy-notes)
- [Building](#building)
- [Signing a release](#signing-a-release)
- [Status and known limitations](#status-and-known-limitations)
- [Roadmap](#roadmap)
- [Documentation](#documentation)
- [Licence and credits](#licence-and-credits)

---

## What's new

### A redesigned interface

The whole app moves to one consistent design system called "Pine". It has colour tokens for light and dark themes, spacing and size tokens, and one family of line icons.

- **Dark mode follows the system.** Night mode no longer loses screen transitions or the settings theme, and text no longer turns washed out on dark surfaces.
- **Contact list:**
  - Flat 72 dp rows.
  - One presence dot on the avatar: grey offline, amber TCP, green UDP.
  - Short timestamps (`14:02`, `Tue`, `Mar 4`).
  - An unread pill that grows with the count and shows "99+".
  - Muted chats are greyed out.
  - Groups and conferences use the same row layout as contacts.
- **Header and drawer:**
  - A single header: menu, title, search and the own-status dot.
  - A drawer with an account header and consistent icons.
  - Menus are themed correctly in light mode.
- **Profile, Settings, About and Maintenance** are rebuilt as cards. The About page shows the version, build and licence. Screens that lacked a back arrow now have one.
- **Add friend and new group screens** use one card with the input and help text, plus a clear primary button.
<p>
  <img src="docs/screenshots/06_welcome.png" width="22%" alt="Welcome and set-password screen">
  <img src="docs/screenshots/07_contacts_dark.png" width="22%" alt="Contact list in dark mode">
</p>

- **Password screens:**
  - Set password, unlock and wrong password have a calm, readable layout.
  - A warning says forgotten passwords can't be recovered.
  - A quiet "Skip, generate one for me" option.
  - Build info on a single centred line.
- **Dialogs** have rounded corners and sentence-case buttons.
- **A new launcher icon** (adaptive, with a monochrome layer for themed icons).
- **Accessibility:** 48 dp touch targets on the main controls, content descriptions on icon buttons, and unread counts announced by TalkBack.

### Chats

- **Message bubbles:**
  - Light and dark palettes with 16 dp corners.
  - Proper inner padding and a 3 dp gap between messages, so bubbles no longer touch.
  - The time and delivery state sit inside the bubble, bottom right.
- **Delivery icons:** a clock while pending, one tick when sent, two accent ticks when read. If the sent and delivered times differ by more than a minute, the bubble shows both.
- **Other details:**
  - A themed background in place of a stretched wallpaper.
  - Date pills.
  - A translucent selection highlight.
  - A rounded input field.
  - A round send button.
- **One chat header:** back, avatar, name, last seen, call buttons and a menu, where there used to be two stacked bars.
- **Message selection:** Back clears the selection before it closes the chat.
- **Files and photos:**
  - "Save to device" and "Open with another app" sit inside the card, in a footer next to the time.
  - New accept and decline buttons for incoming files.
  - The photo viewer has new icons and an "Encrypted" badge.
- **Attach sheet:** the paperclip opens a sheet with *Photo or file* and *Location*.

### Calls

- The audio call screen has a gradient background, a large avatar, the contact's name, and a status line ("Incoming audio call", "Calling…", or the duration).
- Accept and decline are round green and red buttons. Mute, speaker, camera flip, echo cancellation and volume are grouped as pills.
- Codec and bitrate debug text moved into a small, readable line, out of bright overlays.
- The "Waiting for *name* to come online" screen has a spinner and a clear Cancel button.
- In group audio, push-to-talk is a themed disc that shows clearly when you are talking.

### Location in chats

TRIfA-ng includes live location sharing. It uses the same wire format as ToLoShare: Tox lossless packet 183.

- **From any chat**, through the attach sheet or the header menu, you can:
  - **Send my current location:** one message with an OpenStreetMap link and the accuracy.
  - **Share live location with *name*:** an on/off switch for this contact.
  - **Open map:** a map centred on this contact.
- **A banner under the chat header** shows when you share your live location with this contact, when they share theirs with you, or both. It shows the distance and the time of the last update. You can tap it to open the map, or tap **Stop**.
- **The map screen** shows your position and your contacts' positions, a privacy card, and a sheet to choose who you share with. It credits "© OpenStreetMap contributors", as the OpenStreetMap tile usage policy requires; tapping the credit opens the copyright page.
- **Consent is per contact and off by default.** It survives restarts.
- **Location is never written to disk.** Received positions are kept in memory only, with a bounded trail.
- **A foreground service with a notification** does the sending. Leaving the map can't silently keep sharing going, and the notification has a stop action.
- The protocol, policy and state code is a separate pure module (`:geoloc`) with unit tests. They include fuzzing with random and truncated packets.

### Navigation

- Back on the main screen sends the app to the background instead of closing it. The list position and the Tox connection survive, and returning to the app is instant.
- All chat screens have an up arrow that behaves exactly like system back.
- Screens slide in and out consistently (250 ms, reversed on back).
- Drawer entries are routed by a stable ID. Before, adding an entry could make another entry open the wrong screen.
- New drawer entries: **Live location** and **Relay (ToxProxy)**, a read-only status view.

### Security, performance and fixes

- **Encrypted-storage content provider is no longer exported.** Before, any app on the device could call it. Sharing a file with an app you pick still works through per-file permissions.
- **Faster saves.** The encryption key for the Tox save file is derived once per password and cached. Before, scrypt ran on every save, taking 50–300 ms and about 16 MB of RAM. The file format is unchanged.
- **File auto-accept fix:**
  - Limits used `* 1014 *` instead of `* 1024 *`. The bug also exists in TRIfA, ToLoShare and ToFShare.
  - The decision logic is now a pure, tested module (`:fileshare`).
  - A transfer that is already running or that you paused is no longer re-accepted.
- **Build toolchain** updated to NDK 27 and compileSdk 34 for the library modules. Native warnings from a vendored header are fixed without relaxing `-Werror` for the project's own code.
- **The "allow screenshots" setting now works after a cold start.** The main screen checked the setting before loading it, so it always blocked screenshots after the app was restarted.
- **The 16 KB page-size linker flag** is passed to the linker instead of the compiler, as Android 15 requires.
- **Fixed in MainActivity:**
  - A dead helper that logged raw message bytes was removed.
  - `onCreate()` was split into named steps.
  - JVM unit tests were added to `:app`.

---

## Differences from TRIfA

| | TRIfA | TRIfA-ng |
|---|---|---|
| App ID | `com.zoffcc.applications.trifa` | `com.kaznau.trifang` |
| Name on the phone | TRIfA | TRIfA-ng |
| Installs next to the other | — | Yes: separate app, separate data |
| Release signing key | zoff99's | This fork's own key |

- **Separate data.** TRIfA-ng doesn't see TRIfA's profile or chats. To move your identity, export it from TRIfA (Maintenance → export) and import it in TRIfA-ng. Don't run the same Tox ID in both apps at the same time.
- **The Java package is unchanged** (`com.zoffcc.applications.trifa`). Only the app ID differs, so this fork stays easy to compare and merge with upstream.
- **Push notifications** depend on the external [Tox Push Msgs](https://github.com/zoff99/tox_push_msg_app) helper app. Whether it delivers tokens to the new app ID is **not verified yet**.
- **"Join TRIfA group"** in the drawer joins upstream's public TRIfA group.

## Privacy notes

- Messages, calls and files go peer to peer over Tox, as in TRIfA. Your data is encrypted on the device.
- **Live location** goes only to the contacts you enable, directly over Tox.
- **The map** loads OpenStreetMap tiles from `tile.openstreetmap.org`. This reveals the area you are looking at, and your IP address, to the OpenStreetMap tile servers. The tile cache stays inside the app's private storage.
- **"Send my current location"** sends a text message with an `openstreetmap.org` link. Your contact's device opens that link only if they tap it.
- Screenshots are blocked by default (`FLAG_SECURE`). You can change this in Settings.

## Building

Requirements:
- JDK 17 or newer
- Android SDK with platform 34 and build-tools 34.0.0
- NDK 27.0.11718014

```bash
cd android-refimpl-app
./gradlew :app:assembleDebug
./gradlew :geoloc:testDebugUnitTest :fileshare:testDebugUnitTest :app:testDebugUnitTest
```

On Windows use `gradlew.bat`. `local.properties` must point to your SDK (`sdk.dir=...`).

The native Tox library (`libjni-c-toxcore.so`) is prebuilt and fetched by the build, as in upstream. Changes to `jni-c-toxcore/jni-c-toxcore.c`, such as the save-key cache, only take effect in a build that recompiles that library.

## Signing a release

Release signing reads `android-refimpl-app/keystore.properties`. That file, `*.jks` and `*.keystore` are git-ignored, so **never commit your key**.

```properties
storeFile=/path/to/trifa-ng-release.jks
storePassword=...
keyAlias=trifa-ng
keyPassword=...
```

```bash
./gradlew :app:assembleRelease     # → app/build/outputs/apk/release/app-release.apk
apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk
```

Releases publish the signing certificate's SHA-256 fingerprint, so you can check an APK before installing it. Without `keystore.properties`, `assembleRelease` produces an unsigned APK.

## Status and known limitations

This is an early fork.

**Tested on an Android 14 emulator** (earlier builds were also installed on Samsung phones):
- the contact list, chats and bubbles
- file and photo cards (outgoing)
- the photo viewer
- the password screens
- the incoming and waiting call screens
- the attach and location sheets and the live-location banner
- side-by-side install with TRIfA

**Not verified yet:**
- a full answered call with the new call screen
- incoming bubbles and received-photo cards on a real device
- sending a current location to a real contact
- push notifications with the new app ID

**Other limitations:**
- Translations: new strings are in English only. The 30 other languages fall back to English for them.
- `targetSdk` stays at 33. Raising it changes foreground-service and permission rules across the whole app, so it needs its own test pass.

## Roadmap

- Empty states, a floating "new chat" button, a long-press message sheet, and readable file sizes on file cards.
- Raising `targetSdk`, a minified release build, and stripped native libraries (the APK is large today).
- Exploring Briar-style transports:
  - built-in Tor instead of Orbot
  - an offline mode over Wi-Fi or hotspot
  - store-and-forward bundles on memory cards
  - Bluetooth

## Documentation

| File | Content |
|---|---|
| [docs/CHANGES.md](docs/CHANGES.md) | Change log with file-level detail |
| [docs/UX_AUDIT.md](docs/UX_AUDIT.md) | UX audit, journey maps, design system |
| [docs/NAVIGATION.md](docs/NAVIGATION.md) | Navigation refactor and measurements |
| [docs/AUDIT.md](docs/AUDIT.md) | Security and quality findings |
| [docs/PRODUCT.md](docs/PRODUCT.md) | Architecture of the location and file-share modules |
| [README.upstream.md](README.upstream.md) | The original TRIfA README |

## Licence and credits

TRIfA-ng is free software under the **GNU GPL v3** ([LICENSE-GPLv3](LICENSE-GPLv3)). Upstream TRIfA is dual-licensed GPLv2/GPLv3. This fork is distributed under GPLv3, and all original copyright notices are kept.

- **TRIfA** by [zoff99](https://github.com/zoff99): the app, the Tox JNI layer and everything this fork builds on. Please support the original project.
- **[c-toxcore](https://github.com/TokTok/c-toxcore)**: the Tox protocol implementation.
- **[ToLoShare](https://github.com/zoff99/ToLoShare)** by zoff99: the location packet format this fork stays compatible with.
- **[osmdroid](https://github.com/osmdroid/osmdroid)** (Apache 2.0): the map view. Map data © [OpenStreetMap contributors](https://www.openstreetmap.org/copyright), ODbL.
