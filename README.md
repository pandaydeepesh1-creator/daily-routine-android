# Daily Routine

Android checklist app for a personal daily routine.

## Current app features
- Daily checklist with editable, addable, and removable tasks.
- Four selectable gradient backgrounds.
- Reminder interval choices: 25 minutes, 45 minutes, 1 hour, 90 minutes, 2 hours, and custom (5–360 minutes).
- User-triggered app status report sharing.
- Local JSON backup and restore for tasks and preferences.
- Daily task reset and reminder scheduling.

## Privacy
The status report is generated only when the user taps **Share app status**. Backup files are saved only to a location the user chooses. The app does not silently upload checklist data.

## Build and signing
The GitHub Actions workflow builds a release APK using the protected repository secret `DAILY_ROUTINE_SIGNING_BUNDLE`. The secret is a base64-encoded JSON object with:
- `keystore`: base64-encoded JKS keystore
- `store_password`
- `key_alias`
- `key_password`

Never commit the signing bundle or keystore to this public repository. Once the first APK is installed with this permanent signing key, future APK updates can be installed over it as long as the same key is retained.

## Device limitations
Full-screen reminder behavior and exact alarms depend on Android and device-manufacturer permissions/settings. Verify these on the target phone after installation.
