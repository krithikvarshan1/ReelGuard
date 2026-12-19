# Security policy

## Report a vulnerability privately

If GitHub offers **Report a vulnerability**, use the [repository's security tab](https://github.com/krithikvarshan1/ReelGuard/security) to contact the maintainer privately. If private reporting is unavailable, ask [the maintainer](https://github.com/krithikvarshan1) for a private channel. A public issue requesting a contact method should omit technical details.

Include the affected commit or version, Android version, permissions enabled, expected behavior and potential impact. Use a test account and redact all personal data. Never send a passphrase, signing key, credential file, private message or accessibility dump.

## Trust boundaries

- Accessibility can read screen content and interact with apps. Review the source and signing identity before enabling it. The Instagram package filter limits the events the service requests.
- The overlay permission allows windows above other apps. ReelGuard uses small touch targets and a counter during Instagram sessions. Removal can lag briefly during transitions.
- Device Admin is optional and declares no device policies. It can be deactivated through Android Settings. Strict Mode controls the in-app pause. It cannot enforce removal restrictions against the device owner.
- No network permission or analytics are included. Local history is stored in app-private preferences and is erased when app data is cleared. It is not a tamper-proof audit log.
- Keep the Android signing key and its backups outside the repository. Do not enable Accessibility on unfamiliar builds.

The [engineering review](REVIEW.md) documents the tested build and its limitations. Review the [installation guide](docs/building.md) before changing signing identities.
