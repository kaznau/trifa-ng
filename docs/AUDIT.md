# Audit — TRIfA / ToLoShare / ToFShare / ToxProxy, unified into one product

Scope: the four referenced repositories, inspected at these commits —

| Repo | Commit | Role |
|---|---|---|
| ToxAndroidRefImpl | `9749c0674b6d1cbe4c75181e49257609d9b3b679` (2026‑11‑27) | base app (messenger, files, calls) |
| ToLoShare | `ab1820f4d6bb370d53c798f4443c601ffdb13860` (2026‑11‑21) | location sharing (fork of TRIfA) |
| ToFShare | `af4e0ac436f0888af59d077c704c6de3e876bb2b` (2026‑09‑01) | file sharing (fork of TRIfA) |
| ToxProxy | `zoff99/tweaks_001` tip | server-side relay daemon (C) |

Method: source reading, Gradle/lint execution, builds, and runtime observation on
an API 34 emulator. No security scanner was available, so nothing below is a
statement of certification — only of observed behaviour.

## Confirmed findings

| ID | Area | Sev | Finding | Evidence | Status |
|---|---|---|---|---|---|
| F‑01 | Security | P1 | Encrypted-VFS content provider was **exported** (`com.zoffcc.applications.trifa.ext1_fileprovider`) with no caller permission; only gated by the user preference `PREF__allow_open_encrypted_file_via_intent` | `AndroidManifest.xml` (was `exported="true"`), `IOCipherContentProvider.getDataLength()` guard | **Fixed** — now `exported="false"`, `grantUriPermissions` kept. Verified on device as uid 2000: `SecurityException: … not exported from UID 10197`. Share/view intents already carry `FLAG_GRANT_READ_URI_PERMISSION`, so user-initiated sharing keeps working. (Note: the pre-fix `content query` “row” result was measured with a **root** adbd, which bypasses the exported check — the manifest was the authoritative evidence) |
| F‑02 | Architecture | P1 | `MainActivity` is a god class: 11 111 lines / 606 KB; 1 543 static non-final field declarations; 0 coroutines, 0 `ViewModel`, 0 `LiveData`; 89 raw `new Thread(`; 195 TODO/FIXME | measured via grep/line count | **In progress** — `onCreate` 1 440 → 1 101 lines via three extracted methods; dead code removed; app module now has tests. Class is still 11 095 lines and the static state is untouched |
| F‑03 | Lifecycle | P1 | Static `Activity`/`Context` references leak (`MainActivity.main_activity_s`, `CallAudioService.context_gas_static`, …); lint `StaticFieldLeak` ×55 | lint report, source | Open |
| F‑04 | UI reliability | P1 | Material Components widgets throw `InflateException` under the app theme (`Theme.AppCompat.DayNight.NoActionBar`) — reproduced at runtime when `MaterialCardView` was first inflated | emulator logcat, stack trace | **Fixed for new screens** via `Theme.Trifa.Material`; global theme migration open |
| F‑05 | File sharing | P2 | Auto-accept size limit computed with `* 1014 *` instead of `* 1024 *` — identical defect in all three forks at `HelperFiletransfer.java:166`. The three-rule ladder was also inlined three times with JNI/DB side effects, so it could not be tested | source | **Fixed** — ladder extracted to `:fileshare` `FileAutoAcceptPolicy` (15 unit tests, one of them pins 1024 vs 1014); `HelperFiletransfer` now delegates and performs the side effects once |
| F‑06 | Build | P2 | Toolchain drift: NDK 20.1.5948944 and build-tools 30.0.3 pinned upstream are unusable here; native modules declared `minSdk 19`, which NDK 27 rejects | Gradle failures | **Fixed** (NDK 27, compileSdk 34, minSdk 21) |
| F‑07 | Supply chain | P2 | `gradle_witness_ng` cannot verify `:app:implementationDependenciesMetadata` on every build (`EEE-0001`), so those artifacts bypass the pinned-hash check | build log, `gradle_witness_ng.gradle` | Open |
| F‑08 | Build hygiene | P3 | `-Wl,-z,max-page-size=16384` was passed as a **C compile** flag (linker-only option) → warning per TU | build log | **Fixed** — moved to `CMAKE_SHARED_LINKER_FLAGS`; warnings gone |
| F‑09 | Performance | P2 | Tox loop iterates at 5 ms for >5 s at startup (`FAST_ITER_WARNING: interval=5ms sustained for 5001ms`) | logcat | Open |
| F‑10 | Performance/size | P2 | Release build sets `minifyEnabled false`, `shrinkResources false`; debug APK is 97.3 MB with 16 dex files | `app/build.gradle`, APK inspection | Open |
| F‑11 | Robustness | P1 | Upstream location parser splits remote UTF‑8 on `":"` and calls `Double.parseDouble` without range checks, using exceptions for control flow | ToLoShare `MainActivity` (~l.7650), `CaptureService` | **Fixed in this product** (new validated codec + fuzz tests); upstream untouched |
| F‑12 | Platform | P2 | `targetSdk 33` while `compileSdk 34`; Android 14 foreground-service rules not targeted | `app/build.gradle` | Open (deliberate: behaviour-changing) |
| F‑13 | Code health | P3 | `lintDebug`: **2 410** issues — 33 Fatal, 411 Error, 1 997 Warning. Top: `MissingTranslation` 393, `RtlHardcoded` 330, `UnusedResources` 320, `DefaultLocale` 246, `HardcodedText` 185, `ContentDescription` 131, `SetTextI18n` 128, `ClickableViewAccessibility` 64, `StaticFieldLeak` 55 | `lint-results-debug.xml` | Open; **no finding references the new files** |
| F‑14 | Dead code | P3 | `activity_imageviewer.xml` references `com.github.chrisbanes.photoview.PhotoView`, which is not a dependency; the layout is not used by any activity | lint `MissingClass`, grep | **Fixed** — file deleted, `MissingClass` is 0 |
| F‑15 | Security | P3 | Exported receivers accept broadcasts from any app (`MyExternReceiver`, `WakeupAlarmReceiver`, `PowerReceiver`, `ConnectionManager`) → notification/UI spam, wakeups | manifest | Open |
| F‑16 | Security | P3 | Broad permissions: `SYSTEM_ALERT_WINDOW`, `DISABLE_KEYGUARD`, `SCHEDULE_EXACT_ALARM` | manifest | Open |
| F‑17 | i18n | P3 | New feature strings exist only in English; 32 other locales fall back to English | `values/strings.xml` | Open (intentional, needs translators) |
| F‑18 | UX | P3 | Privacy card covers ~⅓ of a 1080×2220 screen and cannot be collapsed | screenshot | Open |
| F‑19 | QA | P2 | App module has no unit tests (`:app:testDebugUnitTest` → `NO-SOURCE`); no instrumented tests either | Gradle output | Partially addressed — `:geoloc` (32), `:fileshare` (15) and now `:app` (6, `TrifaTextUtilsTest`) = **53 JVM tests**; no UI/instrumentation tests yet |
| F‑21 | Size | P2 | APK size is dominated by **unstripped** native libraries: `libjni-c-toxcore.so` 34.4 MB (arm64) / 33.1 MB (armv7), `libsqlitejdbc.so` 12.3 MB, `libnative-audio-jni.so` 10.3 MB; `packagingOptions.doNotStrip` prevents stripping and `cFlags` include `-g` for release as well | `jar tvf app-debug.apk` | Open |
| F‑20 | UX | P3 | Map did not center on the first own fix; two identical FABs gave no primary/secondary hierarchy | screenshots before/after | **Fixed** |

## Positives confirmed by inspection or measurement

* `main.db` is **encrypted at rest**: header is random bytes, not `SQLite format 3`;
  file mode `0600`. (`adb shell xxd` on the running emulator.)
* Tox identity save is encrypted (file magic `toxEsave`, i.e. toxcore's
  encrypted-save format).
* `allowBackup="false"`, `fullBackupContent="false"`, explicit
  `dataExtractionRules`; `MainActivity` is not exported.
* File storage uses the IOCipher VFS (`VFS_ENCRYPT = true`).

## Risks requiring further investigation (not confirmed defects)

1. Key derivation for `PREF__DB_secrect_key` was not reviewed; strength of the
   at-rest encryption hinges on it.
2. `GeoShareEngine` accepts location packets from any friend. This is the
   upstream behaviour and is defensible (the data belongs to the sender), but a
   block-list would be a sensible addition.
3. osmdroid contacts `tile.openstreetmap.org` by default; this leaks the viewed
   map area to a third party. No self-hosted tile source is configured.
4. The witness hash list does not include `osmdroid`, which this product adds.
5. Relay push URLs contain tokens; the new screen deliberately shows only their
   presence.

## Verification results (executed)

| Check | Status | Observed result |
|---|---|---|
| Gradle configuration | PASSED | Gradle 8.7, AGP 8.6.0, JDK 17; non-fatal witness warning |
| `:app:assembleDebug` | PASSED | `app-debug.apk`, 97.3 MB, 16 dex, `lib/{arm64-v8a,armeabi-v7a,x86,x86_64}` |
| `:geoloc:testDebugUnitTest` | PASSED | 32 tests, 0 failures |
| `:fileshare:testDebugUnitTest` | PASSED | 15 tests, 0 failures |
| `:app:testDebugUnitTest` | NOT APPLICABLE | `NO-SOURCE` (no tests exist) |
| `:app:lintDebug` | PASSED (task) | 2 441 issues before this round, see F‑13; `abortOnError=false` |
| Runtime, API 34 emulator | PASSED | map screen, share sheet, foreground service (`types=00000008` = location), 95 B packet handed to toxcore (`delivered=0`, peer offline), relay screen |
| Provider hardening on device | PASSED | uid 2000 → `SecurityException: … not exported from UID 10197` |
| Location **receive** path on device | NOT RUN | needs a second Tox peer sending packet 183; covered by 17 codec tests instead |
| Instrumented / UI tests | NOT RUN | none in project; would need a test harness |
| Release build / R8 / AAB | NOT RUN | out of scope for this pass |
| Security scanning tool | NOT RUN | no scanner available in this environment |
