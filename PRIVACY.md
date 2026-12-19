# ReelGuard privacy policy

Effective December 19, 2026 · Android package `dev.reelguard` · Build 5

ReelGuard is an offline Android app maintained by [krithikvarshan1](https://github.com/krithikvarshan1). It does not require an account. It has no Internet permission, advertising, analytics or remote control. The app does not send data to the maintainer, sell it or share it with third parties.

## Accessibility and touch overlays

Android Accessibility can expose sensitive on-screen information and allow actions on your behalf. ReelGuard starts detection only after you consent in the app and enable the service in Android. It subscribes to events from the standard Instagram app and checks the active window’s package to detect app changes. It skips the contents of other apps.

To recognize the Reels viewer, ReelGuard processes Instagram control labels, identifiers, classes, positions and selection state in memory. It skips labels on password and editable fields. When its fixed rules detect the viewer, it selects Home or presses Back. Optional touch overlays intercept touches on the Reels tab and swipe edge, count attempts and display a session total. Screen content, touch paths and coordinates are never saved or transmitted.

## What stays on your phone

| Information | Purpose and retention |
| --- | --- |
| Salt and device-bound passphrase verifier | Check approvals without saving the passphrase. Stored until app data is cleared or the app is removed. The cryptographic key is held in Android Keystore. |
| Schedule, time zone, preferences, consent and permission state | Apply your settings, detect changes and support local reminders. Updated in place. |
| Session and daily counts, time checkpoints and retry state | Show totals, enforce the wait and retry delay, and end pauses. Updated as sessions, dates and requests change. |
| Activity history | Up to 100 recent timestamped local events, including permission changes, approval outcomes and clock changes. Older entries are replaced. |

App preferences are excluded from Android backup and device transfer. Notifications are optional and may appear on your lock screen according to Android settings. Optional Device Admin adds a deactivation reminder and requests no device-management policies.

## Your choices

In **Review permissions**, turn off overlays or withdraw consent to stop detection and overlays. Revoke the system grant under **Settings → Accessibility**. These actions preserve local history and wait progress. Clear app data or uninstall to erase local records. If Device Admin is active, deactivate it in Android Settings before removal.

## Contact

For privacy questions, contact the maintainer through [ReelGuard on GitHub](https://github.com/krithikvarshan1/ReelGuard/issues). For sensitive reports, use the [private reporting instructions](SECURITY.md). Never post a passphrase, messages or personal screenshots. Information you choose to submit to GitHub is subject to GitHub’s privacy policy.
