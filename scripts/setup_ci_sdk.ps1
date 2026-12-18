#requires -Version 7.0
$ErrorActionPreference = 'Stop'
$version = (& java -version 2>&1 | Out-String)
if ($LASTEXITCODE -ne 0 -or $version -notmatch '25\.0\.4\.1\+1') {
    throw 'Expected Temurin 25.0.4.1+1'
}
if (-not $env:ANDROID_HOME -or -not $env:RUNNER_TEMP -or -not $env:GITHUB_ENV) {
    throw 'This script expects an Actions runner with Android SDK tools'
}

$tools = Join-Path $env:ANDROID_HOME 'build-tools\36.1.0'
if (-not (Test-Path -LiteralPath (Join-Path $tools 'source.properties') -PathType Leaf)) {
    $sdkmanager = Join-Path $env:ANDROID_HOME 'cmdline-tools\latest\bin\sdkmanager.bat'
    & $sdkmanager "--sdk_root=$env:ANDROID_HOME" 'build-tools;36.1.0'
    if ($LASTEXITCODE -ne 0) { throw 'SDK build-tools 36.1.0 installation failed' }
}
if (-not (Select-String -Quiet -LiteralPath (Join-Path $tools 'source.properties') -Pattern '^Pkg\.Revision\s*=\s*36\.1\.0\s*$')) {
    throw 'Expected Android SDK build-tools 36.1.0'
}

$expectedJar = 'd9eb9da824d9e247a352f570f01e1169e725b2954bca9e283a71786c59b59f9a'
$jar = Join-Path $env:ANDROID_HOME 'platforms\android-36\android.jar'
if (-not (Test-Path -LiteralPath $jar -PathType Leaf) -or
    (Get-FileHash -LiteralPath $jar -Algorithm SHA256).Hash -ne $expectedJar) {
    # Use the same hash-pinned SDK revision as ModAVDHostIME.
    $work = Join-Path $env:RUNNER_TEMP ("android-36-r2-" + [guid]::NewGuid().ToString('N'))
    $null = New-Item -ItemType Directory -Path $work
    $archive = Join-Path $work 'platform-36_r02.zip'
    Invoke-WebRequest 'https://dl.google.com/android/repository/platform-36_r02.zip' -OutFile $archive
    if ((Get-FileHash -LiteralPath $archive -Algorithm SHA256).Hash -ne '37607369a28c5b640b3a7998868d45898ebcb777565a0e85f9acf36f29631d2e') {
        throw 'Android 36 r2 archive checksum mismatch'
    }
    Expand-Archive -LiteralPath $archive -DestinationPath $work
    Remove-Item -LiteralPath $archive
    $jar = Join-Path $work 'android-36\android.jar'
}
if ((Get-FileHash -LiteralPath $jar -Algorithm SHA256).Hash -ne $expectedJar) {
    throw 'Android 36 r2 android.jar checksum mismatch'
}
"LAUNCHER_ANDROID_JAR=$jar" | Out-File -LiteralPath $env:GITHUB_ENV -Encoding utf8 -Append
