# Builds the Android APK: copies the web files into the app, runs Gradle, names the APK for the GitHub release.
$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot
$assets = Join-Path $root 'android/app/src/main/assets'
if (Test-Path $assets) { Remove-Item $assets -Recurse -Force }
New-Item -ItemType Directory -Path $assets | Out-Null
Copy-Item (Join-Path $root '*.html'),(Join-Path $root '*.css'),(Join-Path $root '*.js'),(Join-Path $root 'manifest.webmanifest') $assets
Copy-Item (Join-Path $root 'icons') (Join-Path $assets 'icons') -Recurse
$env:JAVA_HOME = 'C:/Users/aldwi/jdk21/jdk-21.0.11+10'
$env:ANDROID_HOME = 'C:/Users/aldwi/.bubblewrap/android_sdk'
Push-Location (Join-Path $root 'android')
try { & ./gradlew.bat assembleDebug --console=plain; if ($LASTEXITCODE -ne 0) { throw 'Gradle build failed' } } finally { Pop-Location }
$ver = (Select-String -Path (Join-Path $root 'android/app/build.gradle') -Pattern 'versionName "([^"]+)"').Matches[0].Groups[1].Value
$out = Join-Path $root ('CSEReadyV' + ($ver -replace '\.','_') + '.apk')
Copy-Item (Join-Path $root 'android/app/build/outputs/apk/debug/app-debug.apk') $out -Force
Write-Host "APK: $out"
