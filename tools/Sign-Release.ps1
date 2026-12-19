# Run from your own Windows account. Build :app:assembleRelease first.
[CmdletBinding()]
param(
    [switch] $Initialize,
    [string] $BackupPath,
    [switch] $IncludeBundle,
    [string] $BuildDirectory = (Join-Path $PSScriptRoot '..\app\build')
)
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Security
$directory = Join-Path $env:USERPROFILE 'AppData\Local\ReelGuard\Signing'
$store = Join-Path $directory 'release.p12'
$wrapped = Join-Path $directory 'password.dpapi'
$apkDir = Join-Path $BuildDirectory 'outputs\apk\release'
$unsigned = Join-Path $apkDir 'app-release-unsigned.apk'
$signed = Join-Path $apkDir 'ReelGuard.apk'
$signer = Join-Path $env:ANDROID_HOME 'build-tools\35.0.0\apksigner.bat'
$keytool = Join-Path $env:JAVA_HOME 'bin\keytool.exe'
$scope = [System.Security.Cryptography.DataProtectionScope]::CurrentUser

if ($Initialize) {
    if (Test-Path -LiteralPath $directory) { throw 'Signing directory exists. Refusing to replace a key.' }
    $root = New-Item -ItemType Directory -Path $directory -Force
    $acl = Get-Acl -LiteralPath $root.FullName
    $acl.SetAccessRuleProtection($true, $false)
    $sid = [System.Security.Principal.WindowsIdentity]::GetCurrent().User
    $acl.AddAccessRule([System.Security.AccessControl.FileSystemAccessRule]::new(
        $sid, 'FullControl', 'ContainerInherit,ObjectInherit', 'None', 'Allow'))
    Set-Acl -LiteralPath $root.FullName -AclObject $acl

    $random = [byte[]]::new(36)
    $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    try {
        $rng.GetBytes($random)
        $protected = [System.Security.Cryptography.ProtectedData]::Protect($random, $null, $scope)
        [IO.File]::WriteAllBytes($wrapped, $protected)
        $env:REELGUARD_P12_PASSWORD = [Convert]::ToBase64String($random)
        & $keytool -genkeypair -storetype PKCS12 -keystore $store -alias reelguard -keyalg RSA -keysize 3072 -sigalg SHA256withRSA -validity 12000 -dname "CN=ReelGuard Release" -storepass:env REELGUARD_P12_PASSWORD -keypass:env REELGUARD_P12_PASSWORD
        if ($LASTEXITCODE -ne 0) { throw 'Key creation failed.' }
    } finally {
        $rng.Dispose()
        [Array]::Clear($random, 0, $random.Length)
        $env:REELGUARD_P12_PASSWORD = $null
    }
}
if (!(Test-Path -LiteralPath $store) -or !(Test-Path -LiteralPath $wrapped)) {
    throw 'Missing private signing files. Use -Initialize only for a new application identity.'
}
$raw = [System.Security.Cryptography.ProtectedData]::Unprotect([IO.File]::ReadAllBytes($wrapped), $null, $scope)
try {
    $env:REELGUARD_P12_PASSWORD = [Convert]::ToBase64String($raw)
    if ($BackupPath) {
        # keytool prompts privately for a NEW backup password and confirmation.
        if (Test-Path -LiteralPath $BackupPath) { throw 'Provide a new backup path.' }
        & $keytool -importkeystore -srckeystore $store -srcstoretype PKCS12 -srcstorepass:env REELGUARD_P12_PASSWORD -destkeystore $BackupPath -deststoretype PKCS12
        if ($LASTEXITCODE -ne 0) { throw 'Key export failed.' }
        return
    }
    if (!(Test-Path -LiteralPath $unsigned)) { throw 'Build :app:assembleRelease first.' }
    & $signer sign --ks $store --ks-type PKCS12 --ks-key-alias reelguard --ks-pass env:REELGUARD_P12_PASSWORD --v4-signing-enabled false --out $signed $unsigned
    if ($LASTEXITCODE -ne 0) { throw 'Signing failed.' }
    if ($IncludeBundle) {
        $bundleDir = Join-Path $BuildDirectory 'outputs\bundle\release'
        $bundle = Join-Path $bundleDir 'app-release.aab'
        $output = Join-Path $bundleDir 'ReelGuard.aab'
        if (!(Test-Path -LiteralPath $bundle)) { throw 'Build :app:bundleRelease first.' }
        $jarSigner = Join-Path $env:JAVA_HOME 'bin\jarsigner.exe'
        & $jarSigner -keystore $store -storetype PKCS12 -storepass:env REELGUARD_P12_PASSWORD -signedjar $output $bundle reelguard
        if ($LASTEXITCODE -ne 0) { throw 'Bundle signing failed.' }
        & $jarSigner -verify $output
        if ($LASTEXITCODE -ne 0) { throw 'Bundle signature verification failed.' }
        Write-Output "Verified $output"
    }
} finally {
    [Array]::Clear($raw, 0, $raw.Length)
    $env:REELGUARD_P12_PASSWORD = $null
}
& $signer verify --verbose --print-certs $signed
if ($LASTEXITCODE -ne 0) { throw 'Signature verification failed.' }
Write-Output "Verified $signed"
