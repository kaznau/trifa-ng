# TRIfA-Suite — unified messenger, live location, file sharing and relay client

This tree is a **product fork** of the Tox Android reference implementation
(`zoff99/ToxAndroidRefImpl`, commit `9749c0674b6d1cbe4c75181e49257609d9b3b679`)
that adds the two features which upstream keeps in separate applications:

| Capability | Upstream project | State in this tree |
|---|---|---|
| Messenger (1:1, groups, conferences, audio/video) | ToxAndroidRefImpl | unchanged base, verified building and running |
| File sharing (E2E, encrypted VFS, auto-accept) | ToxAndroidRefImpl + ToFShare | present; one arithmetic defect fixed |
| **Live location sharing** | ToLoShare | **new module `:geoloc` + map screen + foreground service** |
| **ToxProxy relay** | ToxProxy | client protocol already existed; **new status screen** |

ToxProxy itself is a *server side* C daemon. It is **not** linked into the app:
the phone is the "master" device that pairs with a relay and receives pushed
messages. This fork therefore adds the operator-facing part only — a screen that
makes the relay state visible and diagnosable — and does not vendor the daemon.

## Modules

```
android-refimpl-app/
├── app/               legacy UI + Tox service (Java/Kotlin, GPLv3)
├── geoloc/            NEW: location protocol, policy, state — no UI, unit tested
├── fileshare/         NEW: incoming-transfer auto-accept rules — no UI, unit tested
├── native-audio-jni/  audio (miniaudio/webrtc/rnnoise)
└── loggingstdout/     stdout redirect helper
```

`geoloc` holds everything that can be reasoned about without a device:

* `GeoPacketCodec` — decoder/encoder for the ToLoShare lossless packet
  (id 183, `TzGeo0x:BEGINGEO:...:ENDGEO`). Accepts v0/v1/v2, writes v2.
  The legacy parser used `String.split(":")` plus unchecked `Double.parseDouble`
  on remote input; this one returns a sealed result and never throws.
* `GeoPosition` — immutable value type with coordinate/accuracy validation.
* `FriendLocationStore` — thread safe last-fix + bounded trail per friend.
* `GeoSharePolicy` — per-contact opt-in consent (in-memory and SharedPreferences
  implementations).

The app module only contains the glue:

* `geo/GeoShareEngine` — the single place where location code touches the Tox
  JNI statics; fail-soft lookups, listener fan-out.
* `geo/LocationShareService` — foreground service, type `location`, refuses to
  run without consent, stops itself when the last contact is revoked.
* `MapActivity` — map, marker overlays, privacy status card, share sheet.
* `RelayStatusActivity` — read only ToxProxy relay state.

## Design decisions

1. **Consent is per contact and off by default.** Location is opt-in, persisted
   in `SharedPreferences`; the legacy implementation kept it in a static
   `HashMap` that died with the process.
2. **Location data is never written to disk.** The store is in-memory only, so
   there is no location history to leak, subpoena or back up. Trails are bounded
   (512 points) to keep memory flat.
3. **Sending is owned by a foreground service, not by the screen.** Leaving the
   map cannot stop sharing silently, and the system notification is the
   truthful indicator of the privacy state (with a "stop" action).
4. **The new screens get their own Material theme** (`Theme.Trifa.Material`),
   because the application theme is `Theme.AppCompat.*` and Material widgets
   throw `InflateException` under it. The global theme is untouched.
5. **Drawer navigation is routed by identifier, not row position.** Adding an
   entry used to shift the hardcoded positions and open the wrong screen.
6. **The encrypted-VFS provider is no longer exported.** It is used only by this
   app, which grants per-URI read permissions to the app the user picks; broad
   export served no purpose and widened the attack surface.
7. **File auto-accept rules are a pure component** (`:fileshare`), because the
   inlined ladder shipped an arithmetic defect for years in three projects.

## Build

```bat
set JAVA_HOME=<JDK 17>
set GRADLE_USER_HOME=<optional gradle cache dir>
cd android-refimpl-app
gradlew.bat :app:assembleDebug
gradlew.bat :geoloc:testDebugUnitTest :fileshare:testDebugUnitTest
gradlew.bat :app:lintDebug
```

`local.properties` must point at an Android SDK with platform 34, build-tools
34.0.0 and NDK 27.0.11718014 (the version this tree is pinned to).

## Licence

GPLv3, inherited from TRIfA (`LICENSE-GPLv3`). ToLoShare, ToFShare and TRIfA are
by the same author (zoff99) and are GPLv3 as well, so the combination stays
compatible. Copyright notices of the original files are retained.
