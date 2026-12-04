# Runs the unit tests and builds the test version for the phone (package ...ringspot.dev).
# It is optimized like release (R8, not debuggable): Compose animations stutter in debug builds.
# Release builds are made and signed only by GitHub Actions.
. (Join-Path $PSScriptRoot 'common.ps1')
Initialize-BuildEnvironment
Set-Location $RingSpot.Root

Write-Step 'Unit tests and dev build'
& .\gradlew.bat --no-daemon testDebugUnitTest assembleDev
if ($LASTEXITCODE -ne 0) { Stop-WithError 'Build failed.' }
Write-Ok (Join-Path $RingSpot.Root 'app\build\outputs\apk\dev\app-dev.apk')
