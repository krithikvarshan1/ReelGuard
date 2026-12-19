# Run against the public APK. A certificate pin is useful only when obtained independently.
param(
    [string] $Apk = (Join-Path $PSScriptRoot '..\ReelGuard.apk'),
    [string] $ExpectedSigner
)
$ErrorActionPreference = 'Stop'
$tools = Join-Path $env:ANDROID_HOME 'build-tools\35.0.0'
$signer = Join-Path $tools 'apksigner.bat'
$aapt = Join-Path $tools 'aapt.exe'
$signature = & $signer verify --verbose --print-certs $Apk
if ($LASTEXITCODE -ne 0) { throw 'Invalid APK signature' }
$signature | Select-String 'Verified using v[23] scheme|certificate SHA-256 digest'
if ($ExpectedSigner -and (($ExpectedSigner -notmatch '^[0-9A-Fa-f]{64}$') -or
    ($signature -notcontains "Signer #1 certificate SHA-256 digest: $ExpectedSigner"))) { throw 'Unexpected certificate' }
$manifest = (& $aapt dump xmltree $Apk AndroidManifest.xml) -join [Environment]::NewLine
if ($LASTEXITCODE -ne 0 -or $manifest -notmatch 'dev.reelguard.MainActivity') { throw 'Invalid manifest' }
if ($manifest -match 'android:(debuggable|testOnly).*0xffffffff|E: profileable|E: instrumentation') {
    throw 'Found development features'
}
$permissions = & $aapt dump permissions $Apk
if ($LASTEXITCODE -ne 0) { throw 'Permission inspection failed' }
$allowed = @('android.permission.SYSTEM_ALERT_WINDOW', 'android.permission.HIDE_OVERLAY_WINDOWS',
    'android.permission.POST_NOTIFICATIONS', 'android.permission.RECEIVE_BOOT_COMPLETED',
    'dev.reelguard.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION')
foreach ($line in $permissions) {
    if ($line -match "^uses-permission[^:]*: name='([^']+)'" -and $Matches[1] -notin $allowed) {
        throw "Unexpected permission in $line"
    }
}
foreach ($required in 'BIND_ACCESSIBILITY_SERVICE','BIND_DEVICE_ADMIN','BIND_JOB_SERVICE') {
    if (!$manifest.Contains("android.permission.$required")) { throw "Missing $required" }
}
$resources = (& (Join-Path $tools 'aapt2.exe') dump resources $Apk) -join [Environment]::NewLine
if ($LASTEXITCODE -ne 0 -or $resources -notmatch 'resource (0x[0-9a-f]+) string/instagram_package\s+\(\) "com\.instagram\.android"') {
    throw 'Unexpected accessibility target'
}
$id = $Matches[1]
function Read-GuardResource([string] $Name) {
    if ($resources -notmatch "xml/$Name\s+\(\) \(file\) (res/\S+\.xml)") { throw "Missing $Name" }
    $resource = & $aapt dump xmltree $Apk $Matches[1]
    if ($LASTEXITCODE -ne 0) { throw "Unreadable $Name" }
    return $resource -join [Environment]::NewLine
}
if ((Read-GuardResource 'accessibility') -notmatch "android:packageNames.*@$id") {
    throw 'Missing service package filter'
}
if (((Read-GuardResource 'device_admin') -split '\r?\n' | Where-Object { $_ -match 'E: ' }).Count -ne 2) {
    throw 'Unexpected administrator policies'
}
Add-Type -AssemblyName System.IO.Compression.FileSystem
$archive = [IO.Compression.ZipFile]::OpenRead((Resolve-Path -LiteralPath $Apk).Path)
try {
    foreach ($entry in $archive.Entries) {
        if ($entry.FullName -match '\.(jks|p12|pfx|dpapi|key|keystore)$') { throw 'Possible secret in APK' }
        if ($entry.FullName -notmatch '^classes[0-9]*\.dex$') { continue }
        $reader = [IO.StreamReader]::new($entry.Open(), [Text.Encoding]::ASCII)
        try {
            if ($reader.ReadToEnd() -match 'ReelGuardTree|Log next Instagram tree|dev\.reelguard\.fixture|StrictTests') {
                throw 'Debug or test marker in compiled code'
            }
        } finally { $reader.Dispose() }
    }
} finally { $archive.Dispose() }
Write-Output "Verified production metadata and permission allowlist. APK SHA-256 $((Get-FileHash -LiteralPath $Apk).Hash)"
