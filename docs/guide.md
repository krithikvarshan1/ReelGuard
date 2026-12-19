# Using ReelGuard

ReelGuard runs on Android 8.0 or later and works with the standard Instagram app. Start with the [build and installation guide](building.md) if you haven't installed it yet.

## Setup

1. Open ReelGuard. Leave the wait at 48 hours or select 72 hours. Choose night lock start and end times. The defaults are 22:00 and 09:00. The schedule uses the zone at setup even if you travel. Have your trusted person enter and confirm a unique PIN or passphrase of 6–128 characters. Prefer a long passphrase. The delay, night lock and credential cannot be edited in the app after setup. The app uses a 24-byte random salt, 600,000 PBKDF2-HMAC-SHA256 iterations and an Android Keystore HMAC key. Only the salt and device-bound verification tag are retained for checking the passphrase. After five failures, retries are delayed by 30 seconds, doubling up to 15 minutes. A lost Keystore key cannot be recovered from app preferences. Private preferences also hold counts, times and the edge width.
2. Select **Review Accessibility use**. Read what ReelGuard can see and do. Choose **Decline** to leave detection off or agree to continue. A previous installation also needs this first consent. You can open **Privacy policy** from setup or the permissions screen.
3. To use detection, enable ReelGuard under Android’s installed Accessibility services after reviewing the system warning. If the service was already connected, accepting starts detection immediately. If Android blocks access, respect the restriction. See [Google’s safety guidance](https://support.google.com/android/answer/12623953?hl=en).
4. Select **Enable overlays** for the Reels tab, edge and counter. This uses the connected service without general drawing permission. You can use **Turn off overlays** to keep viewer detection alone. **View dashboard anyway** opens the dashboard with partial or inactive protection.
5. Optional **Review Device Admin** opens Android’s consent screen. Declining leaves all blocking features available. If enabled, Android normally requires deactivation before uninstall. Use **Review in Security settings** or search Settings for **Device admin apps** to deactivate at any time. No approval from a trusted person is required for this system action.
6. Optional **Allow reminders** enables local notifications for missing Accessibility or overlay access and optional admin deactivation. Android 13 and above requests notification permission. Denying it leaves the in-app reminders and history available.
7. Optional **Review permissions → Review battery settings** opens Android's optimisation list. Choose **All apps → ReelGuard → Don't optimise** if your phone frequently suspends the service. This can increase battery use and cannot guarantee uptime.
8. Open Instagram Home. The pill shows the current session count. Adjust the swipe edge between 0 and 24 dp on the dashboard only during an approved pause. Zero disables that strip. The default is 8 dp.

## Operation

- The service uses selected-tab state, visible bounds, resource IDs, classes and accessibility labels. It can click a visible Home button only when the package and an expected resource ID match. Otherwise it uses Back. It limits repeat actions on a stuck screen. It does not intercept network requests. A flash or a missed viewer is possible.
- The tab overlay covers the detected button only. When Home is selected and both tabs are known, the edge strip covers the middle half of the screen on the side toward Reels. **Every touch starting in this strip is consumed** because Android assigns a window before swipe direction is known. Only inward, mostly horizontal motion beyond 24 dp counts. System Back gestures can win. Center swipes, Stories and carousels outside the strip remain usable. The viewer detector is the fallback for gestures that start elsewhere.
- A tab touch, a qualifying edge gesture or a dispatched viewer exit counts as an attempt. Repeated exits during one continuous detection are suppressed. This is an estimate, not proof of a successful block. The pill resets on re-entry after more than five minutes away. The dashboard counts by local calendar day. A lost process can delay the recorded exit time.

## Strict Mode

- **Request unlock** asks the trusted person for the passphrase to start the wait. A valid replacement resets the wait and ends any current pause. An incorrect entry preserves the current timer. You can start a wait at night. Blocking stays on throughout the wait and afterwards until a second approval.
- **Second approval** appears when the wait has elapsed and night lock is inactive. The trusted person enters the same passphrase again. Until approved, an eligible request stays pending. Approval grants at most one hour of paused blocking and access to the swipe edge setting. **Resume now** ends a pause early. **Cancel request** closes a pending request. A completed pause requires both stages again.
- **Night lock** immediately ends a pause at bedtime. At 21:45 with the default schedule, approval permits at most 15 minutes. Approval is unavailable from 22:00 inclusive until 09:00 exclusive. Service checks run when processing Instagram, so a visible change may take a moment. Switching the phone's time zone does not move the schedule.
- **Clock protection** uses elapsed time including sleep. A discrepancy over two minutes between wall time and elapsed time during a request or pause closes it on the next check. Clock corrections can also cause this. After reboot only previously checkpointed progress and new uptime count. An active pause ends. Time powered off and unsaved progress can extend the wait. Clock changes across reboots cannot be fully authenticated offline.
- **Activity history** shows up to 100 local records of requests, failed checks, second approvals, pauses, clock changes, edge changes and observed permission changes. Timestamps reflect detection, displayed in the current zone. There is no external reporting, and clearing app data or uninstalling removes history. Android can delay background work, suppress notifications or stop the app. This is a best-effort record.
- **Protection reminders** check on app return, service connection and disconnection, on admin callbacks, boot and updates, and via a periodic Android job requested every 15 minutes. A missing permission triggers a local reminder on change and approximately daily while missing. Device Admin deactivation triggers a separate one-time reminder. Enable notifications for alerts. The job also checkpoints wait progress. It never grants access or opens Settings.
- Android [owns the accessibility service lifecycle](https://developer.android.com/reference/android/accessibilityservice/AccessibilityService#lifecycle) and normally rebinds enabled services after unlock. The boot receiver cannot start a disabled service or grant permissions.
- Safe Mode, disabling the service, withdrawing consent, clearing data, force-stop, uninstall after deactivating admin, adb access and factory reset can bypass protection. Work profiles, clones, Instagram Lite, browsers, floating windows, split screen, rotation, OEM background restrictions and accessibility changes can reduce coverage. The app is designed for one full-screen Instagram window on the primary display.

## Performance and privacy

Only Instagram accessibility events are subscribed. A background reader handles tree work, with one in-flight scan and a single pending deadline. Vertical motion on a recognized Home feed defers ordinary scans until 220 ms after motion settles. Clicks, window changes and selections take priority. A scan covers at most 350 nodes and 36 levels. The reader checks a 150 ms budget between node calls. Outside scrolling, the first 14 nodes can take up to 450 ms on a busy device. Android system calls can take longer. Password and editable field descriptions are skipped. No screen contents are written to the log or history.

A root-package check runs while Instagram is active to detect when it leaves. Fresh events reduce the need for polling. Once exit is detected the service removes overlays and stops the scan loop. The periodic permission check runs separately. There may be a short delay during an app switch. The Android accessibility framework and transparent overlays have a cost. No universal frame-rate or battery guarantee is possible. See [REVIEW.md](../REVIEW.md) for measurements and limitations.

## Turn off or remove ReelGuard

Choose **Review permissions → Withdraw consent** to stop detection and overlays without losing timers. Disable ReelGuard in **Settings → Accessibility** to revoke the Android service grant. If you enabled Device Admin, search Android Settings for **Device admin apps**, select ReelGuard, and confirm deactivation. Uninstall through Android's app info screen. Uninstalling removes local settings, history, the passphrase verifier and the installation's Keystore key.

## Device checklist

Use your actual Instagram build and record the version, locale and navigation mode. The unit tests use synthetic accessibility observations.

- [ ] On Home, scroll and open Stories and carousels. Confirm normal use away from the configured edge. No Back action should occur.
- [ ] Tap the Reels tab. Check that Home remains, and that the pill and daily total each advance once.
- [ ] Swipe inward from the middle of the configured edge. Then swipe from the center. Verify the strip and viewer fallback separately.
- [ ] Open a full-screen Reel from the feed, a DM, a profile and Explore. Verify each exits to Home or the preceding screen. Verify a normal DM stays open.
- [ ] Switch apps and turn the screen off. Check that the overlays disappear. Reopen within five minutes and check the retained count. Leave for over five minutes and verify only the pill resets.
- [ ] Turn off overlays in ReelGuard. Confirm viewer detection still works. Withdraw consent and confirm detection stops. Disable Accessibility in Android Settings. Confirm the app reflects the missing access on reopening.
- [ ] Start a request and try an incorrect replacement. Confirm the timer continues. Start a valid replacement and confirm the full wait restarts.
- [ ] Verify that expiry alone leaves blocking on. At night, check that approval is unavailable. During the day, try a wrong passphrase then approve with the correct one. Check early resume and automatic relock after one hour or at bedtime.
- [ ] Check the edge control is locked outside an approved pause. Review Activity history for the corresponding events.
- [ ] On a test device, review the admin disclosure, cancel and confirm blocking remains usable. Optionally activate, then deactivate from Android Settings. Confirm deactivation remains available. Enable reminders and test missing permission alerts.
- [ ] Reboot, unlock the phone and check service connection, timer continuity and blocking. Confirm the daily total rolls over at local midnight.
