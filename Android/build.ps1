# Offline build with PowerShell 7 and a local Android SDK.
param(
    [string]$Sdk = $(if($env:ANDROID_HOME){$env:ANDROID_HOME}else{"$env:LOCALAPPDATA\Android\Sdk"}),
    [string]$Java = $(if($env:JAVA_HOME){$env:JAVA_HOME}else{Split-Path (Split-Path (Get-Command javac.exe).Source)}),
    [string]$BuildTools = "35.0.0",
    [string]$KeyStore = "$PSScriptRoot\local-test.p12"
)
$ErrorActionPreference = 'Stop'
$env:JAVA_HOME = $Java
$env:PATH = "$Java\bin;$Sdk\build-tools\$BuildTools;$env:PATH"
$android = "$Sdk\platforms\android-35\android.jar"
if (!(Test-Path -LiteralPath $android)) {throw "Android SDK Platform 35 is missing from $Sdk"}
function Invoke-CheckedProgram {
    param([string]$File, [string[]]$ParamsList)
    & $File @ParamsList
    if($LASTEXITCODE -ne 0){throw "$File failed ($LASTEXITCODE)"}
}
$src = "$PSScriptRoot\app\src\main"
$work = "$PSScriptRoot\out\$([guid]::NewGuid().ToString('N').Substring(0,8))"
New-Item -ItemType Directory -Force "$work\classes","$work\test","$work\dex" | Out-Null
$version = '0.6.0'
Invoke-CheckedProgram aapt2.exe @("compile","--dir","$src\res","-o","$work\res.zip")
$manifest = (Get-Content "$src\AndroidManifest.xml" -Raw).Replace('<manifest ','<manifest package="fr.quadstellar.local" ')
$manifest | Set-Content "$work\AndroidManifest.xml" -Encoding utf8NoBOM
Invoke-CheckedProgram aapt2.exe @("link","-I",$android,"-o","$work\raw.apk","--manifest","$work\AndroidManifest.xml","-A","$src\assets","--min-sdk-version","26","--target-sdk-version","35","--version-code","6","--version-name",$version,"$work\res.zip")
$files = @(Get-ChildItem "$src\java" -Recurse -Filter *.java | Select-Object -ExpandProperty FullName)
Invoke-CheckedProgram javac.exe (@("--release","8","-encoding","UTF-8","-classpath",$android,"-d","$work\classes")+$files)
$tests = @(Get-ChildItem "$PSScriptRoot\tests" -Filter *.java | Select-Object -ExpandProperty FullName)
Invoke-CheckedProgram javac.exe (@("--release","8","-encoding","UTF-8","-classpath","$work\classes;$android","-d","$work\test")+$tests)
foreach ($test in $tests) {
    $class = [System.IO.Path]::GetFileNameWithoutExtension($test)
    Invoke-CheckedProgram java.exe @("-ea","-classpath","$work\classes;$work\test;$android","fr.quadstellar.local.$class")
}
Invoke-CheckedProgram jar.exe @("--create","--file","$work\app.jar","-C","$work\classes",".")
Invoke-CheckedProgram d8.bat @("--release","--min-api","26","--lib",$android,"--output","$work\dex","$work\app.jar")
$archive = [System.IO.Compression.ZipFile]::Open("$work\raw.apk","Update")
try {
    [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($archive,"$work\dex\classes.dex","classes.dex",[System.IO.Compression.CompressionLevel]::Optimal) | Out-Null
} finally {$archive.Dispose()}
Invoke-CheckedProgram zipalign.exe @("-f","4","$work\raw.apk","$work\aligned.apk")
# Keep the local test key private and separate from the published sources.
if (!(Test-Path -LiteralPath $KeyStore)) {
    Invoke-CheckedProgram keytool.exe @("-genkeypair","-noprompt","-keystore",$KeyStore,"-storetype","PKCS12","-alias","localtest","-keyalg","RSA","-keysize","3072","-validity","9000","-dname","CN=Quadstellar Local Test","-storepass","android")
}
$apk = "$PSScriptRoot\out\Quadstellar-Local-$version.apk"
Invoke-CheckedProgram apksigner.bat @("sign","--ks",$KeyStore,"--ks-pass","pass:android","--ks-key-alias","localtest","--v4-signing-enabled","false","--out",$apk,"$work\aligned.apk")
Invoke-CheckedProgram apksigner.bat @("verify","--verbose","--print-certs",$apk)
Invoke-CheckedProgram zipalign.exe @("-c","4",$apk)
Get-FileHash -LiteralPath $apk | Format-List
