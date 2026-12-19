# Contributing to ReelGuard

Changes that improve detection across Instagram versions, preserve normal navigation, or reduce background work are especially useful.

## Reporting a problem

Include the Android version, Instagram version, display language, navigation mode and the route that triggered the issue. Explain what happened with ReelGuard enabled and what you expected. Do not post DMs, raw accessibility trees, real account details or private device logs. Use the [security policy](SECURITY.md) for sensitive findings.

## Making a change

1. Create a branch from `main` and keep the change focused.
2. Follow the [build guide](docs/building.md). Run the release tests, Android lint and the unsigned release build.
3. Add a regression test. For a selector, include both a viewer case and a similar screen that should stay open.
4. Describe the checks you ran and any untested device or Instagram behavior. Use the [device checklist](docs/guide.md#device-checklist) for UI changes.

## Updating Instagram selectors

The production package name is in `app/src/main/res/values/strings.xml`. The accessibility event filter and service share that value. UI-specific matchers live in `app/src/main/java/dev/reelguard/InstagramSelectors.kt`. No variant contains a screen tree logging control. Keep private Instagram screens out of test artifacts.

1. On a test account, compare visible controls and TalkBack labels for normal Home, Stories and the full-screen viewer. Avoid captions or generic video IDs. Use only the minimal control information needed to extend the matching rules.
2. Update the relevant ID suffixes or localized labels. Require corroborating UI signals. Never use the ambiguous `reel_viewer` Stories identifier alone.
3. Add positive and negative synthetic tests to `app/src/test/java/dev/reelguard/GuardTest.kt`. Run the build and signing steps with your own test key before validating on your phone.

## Privacy and scope

Keep production events scoped to the Instagram package. Avoid logging screen contents. Explain any change to permissions, data storage or CPU use. Leave Android's permission and removal controls accessible. Never commit signing files, credentials, generated APKs or local SDK settings.

## Source map

| File under app/src/main | Purpose |
| --- | --- |
| AndroidManifest.xml | Permissions, launcher, system-bound service and boot receiver |
| java/dev/reelguard/MainActivity.kt | Material 3 setup, permission reminders, dashboard and unlock flow |
| java/dev/reelguard/ReelGuardService.kt | Package checks, bounded background tree reading and viewer exit |
| java/dev/reelguard/InstagramSelectors.kt | Instagram matching rules and geometry |
| java/dev/reelguard/OverlayManager.kt | Application overlay windows, gesture counting and pill |
| java/dev/reelguard/GuardStore.kt | Local counters, clocks and BootReceiver |
| java/dev/reelguard/Timing.kt | Session and unlock timing rules |
| java/dev/reelguard/UnlockManager.kt | Credential derivation and request persistence |
| java/dev/reelguard/Verifier.kt | Per-install Android Keystore HMAC |
| java/dev/reelguard/WindowProtection.kt | Obscured touch and screenshot defenses |
| java/dev/reelguard/ScanPolicy.kt | Event priorities and scroll scheduling |
| java/dev/reelguard/GuardAdminReceiver.kt | Optional admin consent, status and deactivation message |
| java/dev/reelguard/ProtectionMonitor.kt | Permission changes, reminders and periodic checks |
| res/xml/ | Accessibility configuration, empty admin policy list and backup exclusions |
| res/values/ and res/drawable/ | Theme, labels and icon |
