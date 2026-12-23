# Run locally on Windows. Passwords are entered at apksigner's private prompts.
param([string]$Keystore, [string]$Alias, [string]$ApkSigner)
$ErrorActionPreference = 'Stop'
$expected = '5607c2141c00ebf7af03d1e01dbd7e73eeb99f76034bcdfad361ada8c99da3ba'
$apk = Join-Path $PSScriptRoot 'BirdScope-1.1.0-unsigned.apk'
$out = Join-Path $PSScriptRoot 'BirdScope-1.1.0.apk'
if (Test-Path -LiteralPath $out) { throw 'Move the existing signed APK before continuing.' }
$hash = ((Get-Content -LiteralPath (Join-Path $PSScriptRoot 'SHA256SUMS') -First 1) -split '\s+')[0]
if ((Get-FileHash -LiteralPath $apk -Algorithm SHA256).Hash -ne $hash) { throw 'Unsigned APK checksum mismatch.' }
if (!$ApkSigner) {
    $sdk = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { Join-Path $env:LOCALAPPDATA 'Android\Sdk' }
    $ApkSigner = Get-ChildItem -Path "$sdk\build-tools\*\apksigner.bat" -ErrorAction SilentlyContinue |
      Sort-Object FullName -Descending | Select-Object -First 1 -ExpandProperty FullName
}
if (!$ApkSigner) { throw 'Install Android SDK Build-Tools or supply -ApkSigner with the path to apksigner.bat.' }
if (!$Keystore) { $Keystore = (Read-Host 'Path to the original BirdScope signing.keystore').Trim('"') }
if (!(Test-Path -LiteralPath $Keystore -PathType Leaf)) { throw 'Keystore not found.' }
$stage = Join-Path $PSScriptRoot ([guid]::NewGuid().ToString() + '.apk')
try {
    $options = @('sign','--ks',$Keystore,'--v4-signing-enabled','false','--out',$stage)
    if ($Alias) { $options += @('--ks-key-alias',$Alias) }
    & $ApkSigner @options $apk
    if ($LASTEXITCODE -ne 0) { throw 'Signing failed. Check the keystore, alias and passwords.' }
    $verification = & $ApkSigner verify --print-certs $stage
    if ($LASTEXITCODE -ne 0) { throw 'Android signature verification failed.' }
    $digests = @($verification | Where-Object { $_ -match 'certificate SHA-256 digest:' })
    if ($digests.Count -ne 1 -or $digests[0] -notmatch "$expected\s*$") {
        throw 'This certificate does not match BirdScope v1.0.0. Use the original key.'
    }
    Move-Item -LiteralPath $stage -Destination $out
    Write-Host "Verified the original certificate. Signed APK saved to $out"
} finally {
    if (Test-Path -LiteralPath $stage) { Remove-Item -LiteralPath $stage }
}
