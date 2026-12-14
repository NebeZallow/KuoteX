# Local Firebase configuration

Gradle can assemble an APK when `google-services.json` is missing. To test Firebase-backed features with your own Firebase project, use a configuration for the Android application ID `com.aistudio.neonmessenger.exijlx`.

Use `app/google-services.json` for both build variants, or put the configuration in `app/src/debug/google-services.json` or `app/src/release/google-services.json` for a specific variant. These paths are ignored by Git. Download the file from Firebase Console or restore it locally from the DPAPI backup `app/google-services.json.enc`.

On the same Windows user account that created the backup, restore it with PowerShell:

```powershell
$encrypted = (Get-Content app/google-services.json.enc -Raw).Trim()
$secure = ConvertTo-SecureString $encrypted
$ptr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)
try {
    $json = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($ptr)
} finally {
    [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($ptr)
}
Set-Content app/google-services.json -Value $json -Encoding utf8NoBOM
```

The encrypted backup uses Windows DPAPI, so it is tied to the Windows account that created it. For another machine, download a fresh configuration from Firebase Console or replace this with a CI secret.

The JSON file was present in earlier Git commits. Rotate or restrict the Firebase API key in Google Cloud and remove the old file from repository history before publishing a cleaned history.

## User search

The Android resource `firestore_database_id` must match the named database in
`firebase.json`. The active account publishes its handle and display name in a
transaction with its private profile. The directory document ID is the Firebase
UID. Its only fields are `username`, `display_name` and `display_name_lower`.
Keep `users/{uid}` owner-only. Deploy `firestore.rules` before releasing a client
that uses `user_directory`.

Signed-in users can search by handle prefix with or without `@`. Plain text also
queries the display name. Each live query returns at most 50 records. The client
merges results by UID and excludes the caller. Multiple users may share a handle.
An account without a private profile gets one on first sign-in with the updated app.

### Older installations

For an authorized migration, install `firebase-admin>=6.6.0` and configure
Application Default Credentials with Firebase Auth read access and Firestore
read/create access. Run from the Android project root.

```sh
python server/backfill_user_directory.py
```

Review the counts and confirm the project in `firebase-applet-config.json`.
To make the eligible profiles searchable by signed-in users, repeat the command
with `--apply`. The migration creates missing entries only. It skips disabled
accounts, unsupported providers and missing or unsafe profiles. It never generates
a handle from an email. On account deletion by an administrator, remove the
corresponding `user_directory/{uid}` document as well.

### Checks

Run `node --test firestore.test.js` with the local Firestore emulator on port 8085
and `@firebase/rules-unit-testing` and `firebase` installed. Keep the test project
set to `demo-no-project`. To test a user-facing change on two devices, keep an
`@handle` query open on one device and register or rename the account on the other.
Verify that the result appears and disappears without retyping and that tapping
the result opens the existing direct chat.
