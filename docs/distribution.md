# Android distribution checklist

## Play Protect and direct installs

Google may block an Internet-downloaded APK that declares Accessibility. Keep Play Protect enabled. Signing, an offline design and reducing permissions do not guarantee installation. See [Google’s warning guidance](https://developers.google.com/android/play-protect/warning-dev-guidance).

For a classification error, review the exact blocked binary and [appeal requirements](https://support.google.com/googleplay/android-developer/contact/protectappeals). Google asks for the SHA-256 of the affected APK uploaded to VirusTotal. Use an existing matching report or obtain the owner’s explicit authorization before any upload. A different build or the signing certificate has a different hash. Never include private keys or credentials.

## Google Play preparation

Build the APK and Android App Bundle from the same checkout. Follow the [signing guide](building.md) for key setup.

```powershell
.\gradlew.bat :app:testReleaseUnitTest :app:lintRelease :app:assembleRelease :app:bundleRelease
.\tools\Sign-Release.ps1 -IncludeBundle
.\tools\Verify-Release.ps1 -Apk .\app\build\outputs\apk\release\ReelGuard.apk
```

The helper writes the signed bundle to `app/build/outputs/bundle/release/ReelGuard.aab`. Keep binaries and keys outside version control. Before enrollment, review [Play App Signing](https://developer.android.com/studio/publish/app-signing) and ensure the app-signing certificate matches existing installs if users need in-place updates. An upload certificate alone does not establish continuity.

### Suggested listing

**ReelGuard**

Stay on Instagram Home with a Reels blocker and a two-stage pause.

ReelGuard uses Android Accessibility to recognize Instagram’s Reels viewer and select Home or Back. Optional touch overlays intercept the Reels tab and a narrow swipe area and show your count. You can choose a 48- or 72-hour waiting period, require a second passphrase approval and keep pauses outside bedtime. Detection can miss new layouts. Instagram and Meta do not sponsor this app.

The service processes Instagram control labels and positions on your phone. It checks the active app so it can remove overlays when you leave. Screen content is never stored or shared. You can withdraw consent and disable the service. Optional Device Admin adds a reminder before deactivation. Deactivate it in Android Settings before uninstalling.

### Publisher checks before release

- Confirm the [target API requirement](https://developer.android.com/google/play/requirements/target-sdk) and inspect the signed release. Build 5 targets API 36.
- Provide a public privacy policy using [the project policy](../PRIVACY.md), verified publisher contact details, content rating, target audience, store assets and accurate Data safety answers. Recheck all dependencies before declaring that nothing leaves the device.
- Complete the [Accessibility declaration](https://support.google.com/googleplay/android-developer/answer/10964491). ReelGuard is a digital wellbeing app. It does not claim disability-tool status. The trigger is a detected Instagram Reels viewer and the fixed action is Home or Back. Describe the optional overlays, screen access, consent and local storage accurately.
- Supply a reviewer video showing launch, setup with test credentials, decline and acceptance paths, Android’s permission screen, the viewer exit, overlays and withdrawal. Use a test device and a private test account. Avoid personal content and secrets.
- Provide reviewer instructions to create their own test passphrase, inspect the dashboard and test detection immediately. A wait applies only to the voluntary pause. Document the optional administrator deactivation path.
- Complete [device checks](guide.md#device-checklist) and applicable Play testing requirements. Review pre-launch reports before considering rollout. A local build or a Play Protect appeal does not publish a Play listing.
