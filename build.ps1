#requires -Version 5.1
# Builds the app-list launcher (components\com.modavd.applist_<versionCode>.apk) without Gradle: Android SDK
# build-tools 36.1.0 (aapt2, d8, zipalign, apksigner), platforms\android-36\android.jar and JDK 17 or newer.
#
#   pwsh -NoProfile -File .\build.ps1 -SdkRoot <SDK root>
#
# Signing: -KeyStore (PKCS12, alias -KeyAlias), password read from -KeyPassFile (default <KeyStore>.pass). Without
# -KeyStore a development key <OutDir>\keys\dev.p12 is generated on first use. Keep official keys outside
# the checkout and use a fresh output directory for each release.
[CmdletBinding()]
param(
    [string]$SdkRoot = $(if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { $env:ANDROID_SDK_ROOT }),
    [string]$OutDir,
    [string]$KeyStore,
    [string]$KeyAlias = 'modavd-dev',
    [string]$KeyPassFile,
    [string]$AndroidJar
)
$ErrorActionPreference = 'Stop'
$PSNativeCommandUseErrorActionPreference = $false

function Invoke-Tool([string]$Exe, [string[]]$ArgList) {
    & $Exe @ArgList | Out-Host
    if ($LASTEXITCODE -ne 0) { throw "$([IO.Path]::GetFileName($Exe)) failed (exit code $LASTEXITCODE)" }
}
function Find-File([string]$Path) {
    if (-not (Test-Path -LiteralPath $Path -PathType Leaf)) { throw "Missing $Path" }
    return $Path
}

if (-not $SdkRoot) { throw 'Pass -SdkRoot or set ANDROID_HOME.' }
if (-not $OutDir) { $OutDir = Join-Path $PSScriptRoot 'out' }
$OutDir = [IO.Path]::GetFullPath($OutDir)
if (-not $PSBoundParameters.ContainsKey('KeyStore')) { $KeyStore = Join-Path $OutDir 'keys\dev.p12' }
elseif (-not $KeyStore) { throw 'Empty -KeyStore' }
$bt = Join-Path $SdkRoot 'build-tools\36.1.0'
$aapt2 = Find-File (Join-Path $bt 'aapt2.exe')
$d8 = Find-File (Join-Path $bt 'd8.bat')
$zipalign = Find-File (Join-Path $bt 'zipalign.exe')
$apksigner = Find-File (Join-Path $bt 'apksigner.bat')
if (-not $AndroidJar) { $AndroidJar = Join-Path $SdkRoot 'platforms\android-36\android.jar' }
$AndroidJar = Find-File $AndroidJar
$javaHome = if ($env:JAVA_HOME -and (Test-Path -LiteralPath (Join-Path $env:JAVA_HOME 'bin\javac.exe'))) { $env:JAVA_HOME } else {
    $javacCmd = Get-Command javac.exe -ErrorAction SilentlyContinue
    if (-not $javacCmd) { throw 'No JDK: set JAVA_HOME or put javac on PATH' }
    Split-Path (Split-Path $javacCmd.Source)
}
$javac = Find-File (Join-Path $javaHome 'bin\javac.exe')
$jar = Find-File (Join-Path $javaHome 'bin\jar.exe')
$keytool = Find-File (Join-Path $javaHome 'bin\keytool.exe')
$env:JAVA_HOME = $javaHome # d8.bat and apksigner.bat find java through it
$env:TZ = 'CET-1'

[xml]$manifest = Get-Content -LiteralPath (Join-Path $PSScriptRoot 'launcher\AndroidManifest.xml') -Raw -Encoding UTF8
$ns = 'http://schemas.android.com/apk/res/android'
$apkName = "$($manifest.manifest.package)_$($manifest.manifest.GetAttribute('versionCode', $ns)).apk"

$apk = Join-Path $OutDir $apkName
if ($PSBoundParameters.ContainsKey('KeyStore') -and (Test-Path -LiteralPath $apk)) {
    throw "Refusing to overwrite $apk. Use a fresh -OutDir."
}
$obj = Join-Path $OutDir 'obj'
if (Test-Path -LiteralPath $obj) { Remove-Item -LiteralPath $obj -Recurse -Force }
$classes = Join-Path $obj 'classes'
$dex = Join-Path $obj 'dex'
$null = New-Item -ItemType Directory -Force $classes, $dex

$KeyStore = [IO.Path]::GetFullPath($KeyStore)
if (-not $KeyPassFile) { $KeyPassFile = "$KeyStore.pass" }
if (-not (Test-Path -LiteralPath $KeyStore -PathType Leaf)) {
    if ($PSBoundParameters.ContainsKey('KeyStore')) { throw "Missing keystore $KeyStore" }
    $null = New-Item -ItemType Directory -Force (Split-Path $KeyStore)
    if (-not (Test-Path -LiteralPath $KeyPassFile)) {
        $bytes = New-Object byte[] 16
        $rng = [Security.Cryptography.RandomNumberGenerator]::Create()
        try { $rng.GetBytes($bytes) } finally { $rng.Dispose() }
        $pass = [BitConverter]::ToString($bytes).Replace('-', '').ToLowerInvariant()
        Set-Content -LiteralPath $KeyPassFile -Value $pass -NoNewline -Encoding ascii
    }
    Invoke-Tool $keytool @('-genkeypair', '-noprompt', '-keystore', $KeyStore, '-storetype', 'PKCS12', '-alias', $KeyAlias,
        '-keyalg', 'RSA', '-keysize', '3072', '-validity', '10000', '-dname', 'CN=ModAVD App List Dev',
        '-storepass:file', $KeyPassFile, '-keypass:file', $KeyPassFile)
} elseif (-not (Test-Path -LiteralPath $KeyPassFile)) {
    throw "Missing keystore password file $KeyPassFile (pass -KeyPassFile)"
}

Invoke-Tool $aapt2 @('link', '-o', (Join-Path $obj 'base.apk'), '-I', $androidJar,
    '--manifest', (Join-Path $PSScriptRoot 'launcher\AndroidManifest.xml'))
[string[]]$sources = @(Get-ChildItem -LiteralPath (Join-Path $PSScriptRoot 'launcher\src') -Recurse -File -Filter *.java | ForEach-Object FullName)
[Array]::Sort($sources, [StringComparer]::Ordinal)
Invoke-Tool $javac (@('--release', '17', '-encoding', 'UTF-8', '-Xlint:all', '-classpath', $androidJar, '-d', $classes) + $sources)
[string[]]$classFiles = @(Get-ChildItem -LiteralPath $classes -Recurse -File -Filter *.class | ForEach-Object FullName)
[Array]::Sort($classFiles, [StringComparer]::Ordinal)
Invoke-Tool $d8 (@('--release', '--min-api', '26', '--lib', $androidJar, '--output', $dex) + $classFiles)
$unsigned = Join-Path $obj 'unsigned.apk'
Copy-Item -LiteralPath (Join-Path $obj 'base.apk') -Destination $unsigned
# The ZIP stores DOS local time; fix both the timestamp and the JVM time zone.
Invoke-Tool $jar @('-J-Duser.timezone=GMT+01:00', '--update', '--file', $unsigned,
    '--date=2000-01-01T00:00:00+01:00', '-C', $dex, 'classes.dex')
$aligned = Join-Path $obj 'aligned.apk'
Invoke-Tool $zipalign @('-f', '-p', '4', $unsigned, $aligned)
Invoke-Tool $apksigner @('sign', '--ks', $KeyStore, '--ks-type', 'PKCS12', '--ks-key-alias', $KeyAlias,
    '--ks-pass', "file:$KeyPassFile", '--v1-signing-enabled', 'false', '--v2-signing-enabled', 'true',
    '--v3-signing-enabled', 'true', '--v4-signing-enabled', 'false', '--out', $apk, $aligned)
Invoke-Tool $zipalign @('-c', '-p', '4', $apk)
Invoke-Tool $apksigner @('verify', '--min-sdk-version', '26', $apk)
$hash = (Get-FileHash -LiteralPath $apk -Algorithm SHA256).Hash.ToLowerInvariant()
Write-Host "$hash  $apkName ($((Get-Item -LiteralPath $apk).Length) bytes)"
