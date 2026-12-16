# Construit l'APK Baguette sans Gradle : aapt2 + javac + d8 + apksigner.
# Usage : powershell -ExecutionPolicy Bypass -File build-apk.ps1
$ErrorActionPreference = 'Stop'

$sdk     = if ($env:ANDROID_SDK_ROOT) { $env:ANDROID_SDK_ROOT }
           elseif ($env:ANDROID_HOME) { $env:ANDROID_HOME }
           else { 'C:\AndroidSdk' }
$java    = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin' } else { 'C:\Program Files\Java\jdk-21\bin' }
$bt      = Join-Path $sdk 'build-tools\36.0.0'
$android = Join-Path $sdk 'platforms\android-36\android.jar'
$racine  = Split-Path -Parent $MyInvocation.MyCommand.Path
$build   = Join-Path $racine 'build'
$dist    = Join-Path $racine 'dist'

Write-Host '1/6 nettoyage'
if (Test-Path $build) { Remove-Item -Recurse -Force $build }
New-Item -ItemType Directory -Force -Path $build, $dist, (Join-Path $build 'classes'), (Join-Path $build 'gen'), (Join-Path $build 'dex') | Out-Null

Write-Host '2/6 compilation des ressources'
& (Join-Path $bt 'aapt2.exe') compile --dir (Join-Path $racine 'res') -o (Join-Path $build 'res.zip')
if ($LASTEXITCODE -ne 0) { throw 'aapt2 compile a echoue' }

Write-Host '3/6 compilation Java'
$sources = Get-ChildItem -Recurse -File (Join-Path $racine 'src') -Filter *.java | ForEach-Object { $_.FullName }
& (Join-Path $java 'javac.exe') --release 8 -encoding UTF-8 -nowarn `
    -classpath $android -d (Join-Path $build 'classes') $sources
if ($LASTEXITCODE -ne 0) { throw 'javac a echoue' }

Write-Host '4/6 dex'
$classes = Get-ChildItem -Recurse -File (Join-Path $build 'classes') -Filter *.class | ForEach-Object { $_.FullName }
& (Join-Path $bt 'd8.bat') --release --min-api 24 --lib $android `
    --output (Join-Path $build 'dex') $classes
if ($LASTEXITCODE -ne 0) { throw 'd8 a echoue' }

Write-Host '5/6 assemblage'
& (Join-Path $bt 'aapt2.exe') link -o (Join-Path $build 'base.apk') -I $android `
    --manifest (Join-Path $racine 'AndroidManifest.xml') `
    -A (Join-Path $racine 'assets') `
    --java (Join-Path $build 'gen') `
    --min-sdk-version 24 --target-sdk-version 36 `
    --version-code 1 --version-name '1.0.0' `
    (Join-Path $build 'res.zip')
if ($LASTEXITCODE -ne 0) { throw 'aapt2 link a echoue' }

Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [System.IO.Compression.ZipFile]::Open((Join-Path $build 'base.apk'), 'Update')
$dex = Join-Path $build 'dex\classes.dex'
if (Test-Path $dex) {
    $entree = $zip.GetEntry('classes.dex')
    if ($entree) { $entree.Delete() }
    [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, $dex, 'classes.dex') | Out-Null
}
$zip.Dispose()

& (Join-Path $bt 'zipalign.exe') -f 4 (Join-Path $build 'base.apk') (Join-Path $build 'aligned.apk')
if ($LASTEXITCODE -ne 0) { throw 'zipalign a echoue' }

Write-Host '6/6 signature'
$ks = Join-Path $racine 'baguette.jks'
if (-not (Test-Path $ks)) {
    & (Join-Path $java 'keytool.exe') -genkeypair -v -keystore $ks -alias baguette `
        -keyalg RSA -keysize 2048 -validity 10000 `
        -storepass baguette -keypass baguette `
        -dname 'CN=Baguette, OU=Outils, O=lengyuan1, L=Paris, C=FR' | Out-Null
}
$apk = Join-Path $dist 'Baguette.apk'
& (Join-Path $bt 'apksigner.bat') sign --ks $ks --ks-pass 'pass:baguette' `
    --key-pass 'pass:baguette' --out $apk (Join-Path $build 'aligned.apk')
if ($LASTEXITCODE -ne 0) { throw 'apksigner a echoue' }

& (Join-Path $bt 'apksigner.bat') verify --print-certs $apk | Select-Object -First 3
$taille = [math]::Round((Get-Item $apk).Length / 1KB, 1)
Write-Host "APK pret : $apk ($taille Ko)"
