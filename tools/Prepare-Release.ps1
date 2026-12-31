# Run after publishing the Windows executable and signing the Android APK.
# This script only stages files locally. It never authenticates or uploads.
[CmdletBinding()]
param(
    [string]$Sdk = $(if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { "$env:LOCALAPPDATA\Android\Sdk" }),
    [string]$BuildTools = "35.0.0",
    [string]$LinuxArm = "$PSScriptRoot\..\Linux\bin\Release\net10.0\linux-arm64\publish\quadstellar-local",
    [string]$WindowsArm = "$PSScriptRoot\..\Relay\bin\Release\net10.0-windows\win-arm64\publish\Quadstellar-Windows.exe",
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

$arm = Get-Item -LiteralPath $WindowsArm
$linux = Get-Item -LiteralPath $LinuxArm
if (($arm.VersionInfo.ProductVersion -split '\+')[0] -ne $version) { throw 'Windows ARM64 version mismatch.' }
foreach ($inputFile in @($arm, $exe)) {
    $stream = $inputFile.OpenRead()
    try {
        $reader = [System.Reflection.PortableExecutable.PEReader]::new($stream)
        try {
            $machine = [string]$reader.PEHeaders.CoffHeader.Machine
            $expected = if ($inputFile.FullName -eq $arm.FullName) { 'Arm64' } else { 'Amd64' }
            if ($machine -ne $expected) { throw "Expected $expected, found $machine" }
        } finally { $reader.Dispose() }
    } finally { $stream.Dispose() }
}
$stream = $linux.OpenRead()
try {
    $head = [byte[]]::new(20)
    $stream.ReadExactly($head, 0, 20)
    if ([System.BitConverter]::ToString($head, 0, 6) -ne '7F-45-4C-46-02-01' -or
        [System.BitConverter]::ToUInt16($head, 18) -ne 183) { throw 'Expected an AArch64 Linux executable.' }
} finally { $stream.Dispose() }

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
    'Quadstellar-Windows-arm64.exe' = $arm.FullName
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
# Give the Linux binary executable permissions even when packaging from Windows.
$linuxName = 'Quadstellar-Linux-arm64.tar.gz'
$target = [System.IO.File]::Create((Join-Path $directory $linuxName))
try {
    $compressed = [System.IO.Compression.GZipStream]::new($target, [System.IO.Compression.CompressionLevel]::Fastest)
    try {
        $archive = [System.Formats.Tar.TarWriter]::new($compressed)
        try {
            foreach ($part in @($linux, (Get-Item "$root\Linux\README.md"))) {
                $entry = [System.Formats.Tar.UstarTarEntry]::new([System.Formats.Tar.TarEntryType]::RegularFile, "quadstellar/$($part.Name)")
                $entry.Mode = if ($part.Name -eq 'quadstellar-local') { [System.IO.UnixFileMode]493 } else { [System.IO.UnixFileMode]420 }
                $inputStream = $part.OpenRead()
                try {
                    $entry.DataStream = $inputStream
                    $archive.WriteEntry($entry)
                } finally { $inputStream.Dispose() }
            }
        } finally { $archive.Dispose() }
    } finally { $compressed.Dispose() }
} finally { $target.Dispose() }
$lines += (Get-FileHash -LiteralPath "$directory\$linuxName" -Algorithm SHA256).Hash.ToLowerInvariant() + '  ' + $linuxName
$lines | Set-Content -LiteralPath "$directory\SHA256SUMS.txt" -Encoding ascii
Get-ChildItem -LiteralPath $directory -File
