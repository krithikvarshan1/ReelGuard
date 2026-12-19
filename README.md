<p align="center">
  <img src="docs/reelguard.svg" alt="ReelGuard" width="100%">
</p>

<p align="center">
  <a href="https://github.com/krithikvarshan1/ReelGuard/actions/workflows/android.yml"><img src="https://github.com/krithikvarshan1/ReelGuard/actions/workflows/android.yml/badge.svg?branch=main" alt="Android CI"></a>
</p>

**ReelGuard** helps you use Instagram Home without getting pulled into the full-screen Reels viewer. It runs locally on Android 8.0 and later, with no internet permission, analytics or account sign-in of its own.

[Build and install](docs/building.md) · [Setup guide](docs/guide.md) · [Privacy](PRIVACY.md) · [Security](SECURITY.md) · [Test results](REVIEW.md) · [Contributing](CONTRIBUTING.md)

## What happens in Instagram?

| When you… | ReelGuard… |
| --- | --- |
| Open Home | Places a transparent touch blocker over the detected Reels tab and shows a session counter. |
| Swipe from the edge | Intercepts touches in a narrow strip on the side toward Reels. The default width is 8 dp. |
| Open a full-screen Reel from a post, DM, profile or Explore | Looks for viewer controls and selected tabs, then selects Home or goes back. |
| Leave Instagram | Removes its overlays and stops scanning. After more than five minutes away, the session count resets on your next visit. |

The dashboard keeps a separate daily total. Inline videos can still play. Instagram changes its layouts frequently, so detection can miss a viewer or briefly show it before going back. The edge strip consumes **all touches** that begin inside it.

## Strict Mode

Ask someone you trust to set and keep the passphrase. A pause takes two approvals.

1. **Request a pause.** The first passphrase entry starts a 48-hour wait, or 72 hours if chosen at setup. Blocking stays on.
2. **Confirm after the wait.** Enter the same passphrase again outside night hours. The default night lock runs from 22:00 to 09:00.
3. **Resume automatically.** The pause ends after one hour or at bedtime, whichever comes first. You can resume earlier.

For example, a pause approved at 21:45 ends at 22:00 with the default schedule. Android's permission and uninstall controls remain available throughout.

## Get started

This repository contains source code. To build it, install **JDK 17**, **Android SDK Platform 36** and **Build Tools 35.0.0**.

```sh
git clone https://github.com/krithikvarshan1/ReelGuard.git
cd ReelGuard
./gradlew :app:testReleaseUnitTest :app:lintRelease :app:assembleRelease
```

On Windows, use `.\gradlew.bat` instead of `./gradlew`. The release build is unsigned. Follow the [signing and installation steps](docs/building.md#sign-for-personal-use), then [set up ReelGuard](docs/guide.md#setup).

## Permissions and privacy

| Access | Purpose |
| --- | --- |
| Accessibility | With in-app consent and Android authorization, detects the viewer and exits it. Events are filtered to `com.instagram.android`. |
| Touch overlays · optional | The connected Accessibility service covers the Reels tab and edge zone and draws the counter. No separate “Display over other apps” permission is requested. |
| Notifications · optional | Reminds you when a protection layer is disabled. |
| Device Admin · optional | Adds a deactivation warning. It requests no lock, password or wipe policies. |

Accessibility is powerful. Review the [security policy](SECURITY.md) before granting access. The app stores a device-bound passphrase verifier, counters, preferences and up to 100 local history events. It does not log accessibility trees.

**Upgrading from build 4?** Open ReelGuard, review Accessibility use and choose whether to enable touch overlays. Existing timers and local settings carry over on a same-key upgrade. Until you consent, detection stays off, even if Android reconnects the service.

If Play Protect blocks an install, leave protection on and stop the installation. See [Google’s explanation](https://developers.google.com/android/play-protect/warning-dev-guidance) and the [distribution checklist](docs/distribution.md).

## Compatibility

ReelGuard targets the standard Instagram app in a single foreground window. Instagram Lite, web browsers and cloned apps are outside its scope. The [engineering review](REVIEW.md) covers emulator tests and synthetic scrolling measurements. Live Instagram behavior still needs verification on your device.

ReelGuard is an independent project and is not affiliated with Instagram or Meta.
