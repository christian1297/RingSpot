# Installs the dev version (optimized test build) on the connected phone (USB or Wi-Fi debugging) and starts it.
# Set ANDROID_SERIAL if more than one device is connected.
. (Join-Path $PSScriptRoot 'common.ps1')
$adb = Get-AdbPath
$apk = Join-Path $RingSpot.Root 'app\build\outputs\apk\dev\app-dev.apk'
if (-not (Test-Path $apk)) { Stop-WithError 'No dev APK. Run build.ps1 first.' }

Write-Step 'Installing RingSpot Dev'
& $adb install -r $apk
if ($LASTEXITCODE -ne 0) { Stop-WithError 'Installation failed.' }
# Compile ahead of time, as an app store install would: otherwise the first minutes run partly
# interpreted and animations stutter.
& $adb shell cmd package compile -m speed -f "$($RingSpot.Package).dev" | Out-Null
& $adb shell am start -n "$($RingSpot.Package).dev/$($RingSpot.Package).MainActivity" | Out-Null
Write-Ok 'installed and started'
