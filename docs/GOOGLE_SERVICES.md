# Local Firebase configuration

`app/google-services.json` is required locally by the Google Services Gradle plugin. It is ignored by Git and must be obtained from Firebase Console or restored from the local DPAPI backup `app/google-services.json.enc`.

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
