# Security and performance review

## Build 5

The release targets Android 16 (API 36) and still supports Android 8 (API 26). It retains the build 4 signing identity. The release verifier rejects the general overlay permission. The user must consent before detection, including on upgrade. Touch overlays have a separate opt-in and use the connected Accessibility service. The app still declares Accessibility, so Play Protect can block a direct install. The following are local engineering checks, independent of Google review.

- **Signed APK SHA-256** — `14eee7e22430b32b8b253a85d1b5643a01496c0b15f139c62929ac613c4e24ed`. Signature schemes v2 and v3, permission allowlist, package filter and empty Device Admin policies verified.
- **Signed bundle SHA-256** — `ceb252c0c5cc045a45b084de2b3bd09a0e758c249cd8c1f8e18fe5d89ae37de5`. JAR signature verified with the same self-signed Android certificate. This is the local upload artifact. Play-distributed APKs may have different signatures.
- **Local results** — 20 JVM tests passed. Release lint had zero errors and 20 warnings about Kotlin extension style, formatting, localization and touch accessibility.
- Test coverage includes a slow viewer transition and navigation lookup under load. Successful exit actions are no longer retried during continuous detection. A rejected dispatch can be retried once. Outside scrolling the first 14 nodes have a bounded grace period. See the [setup guide](docs/guide.md#performance-and-privacy).
- Device tests cover initial denial, separate overlay consent, revocation during a wait, credential verification, simulated time, night lock, history, touch filtering and Keystore.
- **API 36 emulator** — the synthetic benchmark showed separate tab, edge and counter windows. A tab tap stayed on the feed. Opening the viewer from a row returned to the feed once and kept it open. Switching to the dashboard removed the windows. During a package update the service needed time to reconnect. One edge swipe activated Android Back and left the fixture before a viewer opened. System gestures can take priority. The emulator also showed a System UI timeout during startup. These checks do not establish physical-device performance or compatibility with live Instagram.
- [Privacy policy](PRIVACY.md) · [Distribution checklist](docs/distribution.md)

## Build 4 archival review

This engineering review covers a locally signed build. The repository contains source and verification tools. The binary and its private key are excluded. The checks below do not constitute an independent security audit. The release was built with JDK 17, Gradle 8.13, Android Gradle Plugin 8.11.1, minSdk 26, compileSdk 36 and targetSdk 35. Android package `dev.reelguard`, versionCode 4.

- **Signing identity** — dedicated 3072-bit RSA key, APK signature schemes v2 and v3 verified. Signing certificate SHA-256 is `bf137eaa6c3ce4b0fe8260cecb4afaaff4b40b6c5b48fbdd5dcea36286587f13`. An APK signature authenticates the signer and file integrity. It does not validate app behavior.
- **Exact binary** — SHA-256 `2c18a789dd3dc4317e7255a3e46b81f26ae9596c91a0951473374907cf96a425`. Run `Get-FileHash .\ReelGuard.apk` in PowerShell. For a review of manifest and signature properties use `tools\Verify-Release.ps1` as described in the [build guide](docs/building.md).
- **Build** — R8 optimization and resource shrinking enabled, app debugging disabled. No instrumentation, test runner, screen tree dump feature, or development-only screen capture control in the release. The app's Android manifest disables backup and cleartext traffic. Android 12+ backup rules exclude preferences from both cloud backup and device transfer.
- **Exposed interfaces** — the launcher is public. It accepts no credentials, commands or deep links. System binding permissions protect the accessibility service, job service and admin receiver. The boot receiver and AndroidX startup provider are private. The AndroidX profile installer receiver is protected by the system DUMP permission. Notifications use immutable, explicit intents.
- **Permissions** — the release has no INTERNET, storage, contacts, SMS, camera, microphone or location permission. It requests overlay access, overlay hiding, boot completion, notifications and a package-private AndroidX receiver permission. Accessibility requires separate user authorization. Device Admin requests zero policies. The packaged filter resolves to `com.instagram.android` only. Android accessibility is powerful. The filter limits subscribed events, not everything a granted service could technically read.
- **Screen privacy** — [overlay defenses](https://developer.android.com/privacy-and-security/risks/tapjacking) include secure windows, hidden non-system overlays from Android 12, filtering obscured gestures, and partial-occlusion rejection from Android 10. The time picker applies the same window and gesture rules. Fields turn off autofill, state saving, keyboard learning requests and supported content capture, and are marked sensitive on Android 14+. A malicious keyboard, privileged service, compromised device or person with control of the OS remains outside these defenses.
- **Credential protection** — [Android Keystore](https://developer.android.com/privacy-and-security/keystore) holds a per-install non-exportable HMAC-SHA256 key. A random salt and a keyed verifier of the PBKDF2 result are stored locally. PBKDF2 and Keystore operations run on a worker. Hardware backing depends on device support. A failed key lookup during verification fails closed. Neither device data nor the passphrase alone can restore a lost key. The Windows APK signing key is unrelated to the Android passphrase key.
- **Data handling** — only a limited set of UI metadata is examined to recognize the target. No message text is used. The last 100 local history records, counters, schedule, times and permission status remain in app-private preferences. Those records are not independently encrypted or tamper-proof. The app has no remote management feature. Previous debug APKs and APKs from other sources should not be treated as this release.

### Build 4 test evidence

18 JVM tests passed, including time boundaries, sleep schedule and daylight saving changes, sequential approvals, retry cooldown, boot behavior, scheduling and synthetic selector cases. Release lint finished with zero errors and 20 warnings, primarily resource/localization, AndroidX style, touch accessibility and the requested target API. The transparent views consume touches intentionally. Test with assistive technology on your device if needed.

The instrumentation runner passed using an isolated preference file and a simulated clock on an Android API 36 emulator. This used the test build for the Keystore, verifier, retry, obscured/partially obscured touch, pause, history and edge-lock tests. The release APK was installed separately. A release-signed build completed setup, then the tuned build installed with the same release key, launched with setup preserved and was recognized by Android as a non-debuggable app. With only Accessibility granted, the final signed release reported partial protection and accepted the existing passphrase, starting the 48-hour timer. The packaged Android resources were checked independently of the source.

### Build 4 performance test

The test used a headless x86_64 API 36 emulator, software graphics, 1080 × 2400, and 12-second scrolls in a synthetic app with 80 rows and a fixed tab bar. The benchmark variant uses release optimization, a different package ID, a development signature and only the synthetic target. A separate run uses the actual signed APK, where this same fixture is an unrelated app. No Instagram account, private screens or live service data were involved.

| Condition | Rendered frames per run | Frames Android marked janky per run | 95th percentile frame times |
| --- | --- | --- | --- |
| Early baseline, service off | 663 / 688 | 75 / 50 | 46 / 40 ms |
| Before vertical deferral, benchmark on | 619 / 615 / 669 | 115 / 119 / 72 | 53 / 48 / 42 ms |
| Final benchmark on, synthetic target | 523 / 465 / 502 | 177 / 212 / 202 | 61 / 73 / 65 ms |
| Adjacent control, benchmark uninstalled | 484 / 518 / 527 | 212 / 200 / 187 | 65 / 61 / 61 ms |
| Signed release on, unrelated app | 569 / 535 / 540 | 154 / 181 / 182 | 53 / 61 / 57 ms |

The emulator was visibly limited by rendering and host variability, even with no guard installed. The final synthetic target measured 591 of 1,490 frames marked janky (39.7%), versus 599 of 1,529 (39.2%) in the adjacent disabled control. These sequential observations cannot establish causation or a phone's frame rate. No zero-lag claim is justified.

Whole-second process CPU time via Android `ps` increased by about three seconds before vertical deferral and one second afterwards across three scrolls per condition. The signed release's counter remained at one second throughout the unrelated-app runs. This measurement excludes system and foreground app work. It does not mean zero CPU use.

The synthetic feed displayed the counter, edge zone and tab overlay. The simulated viewer returned to the feed. Switching to the launcher removed the overlays. Removal is asynchronous. In one run a window snapshot shortly after switching still listed the overlays, and a subsequent check showed them gone. No overlay windows were present in the unrelated-app test with the production package filter. No crash appeared in the emulator crash buffer in the final run.

### Reproduce on an isolated emulator

Use a disposable emulator with a single connected adb target. These are local test artifacts only. The fixture contains synthetic rows, runs without a network permission and is excluded from the normal build. The benchmark variant is included only when the performance property is supplied. It shares the release service code. Its test resource overrides the target package. Do not grant test builds accessibility on a personal device.

```powershell
.\gradlew.bat -PperformanceTests :app:assembleBenchmark :fixture:assembleDebug
adb install -r .\fixture\build\outputs\apk\debug\fixture-debug.apk
adb install -r .\app\build\outputs\apk\benchmark\app-benchmark.apk
adb shell am start -n dev.reelguard.fixture/.FeedActivity
```

First measure with Guard benchmark disabled. For build 5, complete setup with a test passphrase, review and agree to the disclosure, enable only the benchmark service in Android Settings on the emulator and choose **Enable overlays** in the app. For each run open the feed, wait for startup to settle, then run the commands below. Inspect the total frames, janky frames and frame percentiles from gfxinfo. For the unrelated-app case remove the benchmark, enable the signed release on the test device and repeat.

```powershell
adb shell dumpsys gfxinfo dev.reelguard.fixture reset
adb shell am start -n dev.reelguard.fixture/.FeedActivity --ez scroll true
Start-Sleep -Seconds 14
adb shell dumpsys gfxinfo dev.reelguard.fixture
```

### Remaining checks

Android 8–15, physical phones, live Instagram layouts, long-term battery use, a 48-hour real-time wait and an actual reboot were not covered by this release test. Timers and boot changes were simulated. Use the [device checklist](docs/guide.md#device-checklist) on a separate test account before relying on the app. Retest after Instagram changes its UI. There is no protection against a compromised OS, loss of the signing key, removal by a device owner or manual revocation of permissions.
