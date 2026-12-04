@echo off
rem Runs the unit tests and builds RingSpot Dev (optimized test version, package ...ringspot.dev).
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\build.ps1" %*
set rc=%errorlevel%
echo.
pause
exit /b %rc%
