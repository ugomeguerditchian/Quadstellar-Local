# Run after publishing the Windows executable and signing the Android APK.
# This script only stages files locally. It never authenticates or uploads.
[CmdletBinding()]
param(
    [string]$Sdk = $(if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { "$env:LOCALAPPDATA\Android\Sdk" }),
    [string]$BuildTools = "35.0.0",
    [string]$WindowsExe = "$PSScriptRoot\..\Relay\bin\Release\net10.0-windows\win-x64\publish\Quadstellar-Windows.exe"
)
$ErrorActionPreference = 'Stop'
$root = (Get-Item -LiteralPath "$PSScriptRoot\..").FullName
$project = [xml](Get-Content -Raw -LiteralPath "$root\Relay\Quadstellar.csproj")
$version = $project.Project.PropertyGroup.Version
if ($version -notmatch '^\d+\.\d+\.\d+$') { throw 'Expected a stable X.Y.Z version.' }

$android = "Quadstellar-Local-$version.apk"
$windows = "Quadstellar-Windows-$version.exe"
$apk = "$root\Android\out\$android"
$exe = Get-Item -LiteralPath $WindowsExe
if (($exe.VersionInfo.ProductVersion -split '\+')[0] -ne $version) { throw 'Windows version mismatch.' }

$bin = Join-Path $Sdk "build-tools\$BuildTools"
$info = & "$bin\aapt2.exe" dump badging $apk
if ($LASTEXITCODE -ne 0 -or $info[0] -notlike "package: name='fr.quadstellar.local' *versionName='$version'*") {
    throw 'Android package or version mismatch.'
}
$signature = & "$bin\apksigner.bat" verify --print-certs $apk
# Public certificate fingerprint of the published APKs. Local development keys must never replace it.
$fingerprint = '95f04e83af653f2f1da311b374180874f4dd88df23050c44ff96f4fc781e6a69'
if ($LASTEXITCODE -ne 0 -or !($signature -match "^Signer #1 certificate SHA-256 digest: $fingerprint$")) {
    throw 'The APK must use the existing release signing certificate.'
}

$directory = "$root\out\releases\v$version"
if (Test-Path -LiteralPath $directory) { throw "Stage already exists. Move it before preparing another build: $directory" }
New-Item -ItemType Directory -Path $directory | Out-Null
$assets = [ordered]@{
    'Quadstellar-Local.apk' = $apk
    'Quadstellar-Windows.exe' = $exe.FullName
    $android = $apk
    $windows = $exe.FullName
}
$lines = foreach ($name in $assets.Keys) {
    $source = $assets[$name]
    $file = Join-Path $directory $name
    Copy-Item -LiteralPath $source -Destination $file
    $sha = (Get-FileHash -LiteralPath $file -Algorithm SHA256).Hash
    if ($sha -ne (Get-FileHash -LiteralPath $source -Algorithm SHA256).Hash) { throw "Copy failed for $name" }
    $sha.ToLowerInvariant() + '  ' + $name
}
$lines | Set-Content -LiteralPath "$directory\SHA256SUMS.txt" -Encoding ascii
Get-ChildItem -LiteralPath $directory -File
