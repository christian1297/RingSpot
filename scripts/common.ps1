# Shared functions of the RingSpot scripts (loaded via dot-sourcing).
Set-StrictMode -Version 2.0

$RingSpot = @{
    Package = 'io.github.christian1297.ringspot'
    Root    = (Split-Path -Parent $PSScriptRoot)
}

function Write-Step([string]$Text) { Write-Host "==> $Text" -ForegroundColor Cyan }
function Write-Ok([string]$Text) { Write-Host "    OK: $Text" -ForegroundColor Green }

function Stop-WithError([string]$Text) {
    Write-Host ""
    Write-Host "ERROR: $Text" -ForegroundColor Red
    exit 1
}

function Get-SdkDir {
    foreach ($candidate in @($env:ANDROID_HOME, $env:ANDROID_SDK_ROOT, "$env:LOCALAPPDATA\Android\Sdk")) {
        if ($candidate -and (Test-Path (Join-Path $candidate 'platform-tools\adb.exe'))) { return $candidate }
    }
    Stop-WithError 'Android SDK not found. Install Android Studio or set ANDROID_HOME.'
}

function Get-JavaHome {
    foreach ($candidate in @($env:JAVA_HOME, "$env:ProgramFiles\Android\Android Studio\jbr")) {
        if ($candidate -and (Test-Path (Join-Path $candidate 'bin\java.exe'))) { return $candidate }
    }
    Stop-WithError 'No JDK found. Install Android Studio or set JAVA_HOME.'
}

function Initialize-BuildEnvironment {
    $env:JAVA_HOME = Get-JavaHome
    $env:ANDROID_HOME = Get-SdkDir
    $env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
    # On Windows, Java creates internal pipes as AF_UNIX sockets in the temp folder. This fails in
    # some environments ("Unable to establish loopback connection"); a short dedicated folder helps.
    $socketDir = Join-Path $env:SystemDrive 'Temp\ringspot-ud'
    New-Item -ItemType Directory -Force $socketDir | Out-Null
    $env:JAVA_TOOL_OPTIONS = "$env:JAVA_TOOL_OPTIONS -Djdk.net.unixdomain.tmpdir=$socketDir".Trim()
}

function Get-AdbPath {
    $adb = Join-Path (Get-SdkDir) 'platform-tools\adb.exe'
    if (Test-Path $adb) { return $adb }
    Stop-WithError 'adb not found.'
}
