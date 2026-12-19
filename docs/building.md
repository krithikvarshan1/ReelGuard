# Building and installing ReelGuard

Use JDK 17, Android SDK Platform 36, Build Tools 35.0.0 and Platform Tools. Set `JAVA_HOME` and `ANDROID_HOME` or configure the SDK path in Android Studio. The included wrapper pins Gradle 8.13 and verifies its distribution checksum. The first build downloads dependencies.

## Build from source

```sh
git clone https://github.com/krithikvarshan1/ReelGuard.git
cd ReelGuard
./gradlew :app:testReleaseUnitTest :app:lintRelease :app:assembleRelease
```

On Windows, use `.\gradlew.bat` in place of `./gradlew`. The release task produces `app/build/outputs/apk/release/app-release-unsigned.apk`. The repository does not include a signing key or a prebuilt APK.

## Sign for personal use

In Android Studio, select **Build → Generate Signed Bundle / APK → APK**. Select the app module and the release variant. Create a private keystore outside the repository or use the same one you used for your last install. Keep a secure backup. See [Android app signing](https://developer.android.com/studio/publish/app-signing).

### Windows signing helper

The optional PowerShell helper uses the JDK and Android SDK from your environment. It creates a dedicated signing identity under `%USERPROFILE%\AppData\Local\ReelGuard\Signing` with a random password protected by Windows DPAPI. This protects the file at rest. Software running as the same Windows user may still be able to use it.

```powershell
# First signing only. Omit -Initialize if you already have the ReelGuard signing files.
.\tools\Sign-Release.ps1 -Initialize

# Check the resulting signature, package filter, permissions and development flags.
.\tools\Verify-Release.ps1 -Apk .\app\build\outputs\apk\release\ReelGuard.apk
```

For the next build, run `.\tools\Sign-Release.ps1` without arguments. To verify the signer against a trusted certificate fingerprint, pass `-ExpectedSigner` followed by its 64 hexadecimal digits to the verification script. A self-built APK signed with your own key will have a different fingerprint from the [reviewed build](../REVIEW.md).

To back up an existing key, run `.\tools\Sign-Release.ps1 -BackupPath 'E:\ReelGuard-backup.p12'` with a new path on secure offline storage. Java prompts for a separate backup password. Store that password separately. Copying the DPAPI file alone to a new Windows account will not recover the password.

## Install

Transfer your signed APK to your phone and open it in Files, or use the following commands after authorizing your own computer for USB debugging. Adjust the path if you signed with Android Studio.

```sh
adb devices
adb install -r app/build/outputs/apk/release/ReelGuard.apk
adb shell am start -n dev.reelguard/.MainActivity
```

Use `adb -s SERIAL` if multiple devices are attached. Disable USB debugging or permission to install unknown apps when you are done. Open the [setup guide](guide.md) to configure Strict Mode.

**Switching from a debug build or a different key** requires uninstalling the previous app first. Deactivate optional Device Admin first if necessary. This erases settings, counters, timers and history. Arrange for your trusted person to set up the new installation. Keep the signing key for future in-place upgrades.

## On-device integration test

Connect only a fresh, disposable Android emulator for this test. Leave the release APK off the emulator because the test build uses a different signing key. The instrumentation APK uses isolated preferences and a simulated clock to test the 48-hour wait and night lock. It needs neither Instagram nor special permissions.

```powershell
.\gradlew.bat assembleDebug assembleDebugAndroidTest testDebugUnitTest lintDebug
adb install -r .\app\build\outputs\apk\debug\app-debug.apk
adb install -r .\app\build\outputs\apk\androidTest\debug\app-debug-androidTest.apk
adb shell am instrument -w dev.reelguard.test/dev.reelguard.StrictTests
```

Look for **PASS** in the instrumentation output. See `app/src/androidTest/java/dev/reelguard/StrictTests.kt` and `app/src/test/java/dev/reelguard/GuardTest.kt`.

For the optional scrolling benchmark, see [the test procedure](../REVIEW.md#reproduce-on-an-isolated-emulator).
