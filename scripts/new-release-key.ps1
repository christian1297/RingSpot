# Creates the permanent release signing key once and hands it to GitHub (SPEC 11.2).
#
# The key gets random passwords and is only kept in a temporary folder. The four values are put on
# the clipboard one after another, to be pasted as secrets of the GitHub environment "release"
# (Settings > Environments > release > Environment secrets). Afterwards the key file is deleted and
# the clipboard is cleared, so the key exists only as a GitHub secret.
#
# Run it once, from the project folder:
#   powershell -NoProfile -ExecutionPolicy Bypass -File scripts\new-release-key.ps1
. "$PSScriptRoot\common.ps1"
$ErrorActionPreference = 'Stop'

$keytool = Join-Path (Get-JavaHome) 'bin\keytool.exe'
if (-not (Test-Path $keytool)) { Stop-WithError "keytool not found: $keytool" }

function New-Password {
    $chars = [char[]]'ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789'
    $bytes = New-Object byte[] 32
    [System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
    -join ($bytes | ForEach-Object { $chars[$_ % $chars.Length] })
}

$dir = Join-Path $env:TEMP ("ringspot-key-" + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory $dir | Out-Null
try {
    $keystore = Join-Path $dir 'release.p12'
    $alias = 'ringspot'
    # PKCS12 keeps a single password for store and key; both secrets get the same value.
    $password = New-Password

    Write-Step 'Creating the release key (RSA 4096, valid for about 27 years)'
    # keytool reports progress on stderr, which Windows PowerShell would turn into an error.
    $ErrorActionPreference = 'Continue'
    & $keytool -genkeypair -keystore $keystore -storetype PKCS12 -alias $alias -keyalg RSA -keysize 4096 `
        -validity 10000 -dname 'CN=RingSpot' -storepass $password -keypass $password 2>$null | Out-Null
    $created = $LASTEXITCODE -eq 0 -and (Test-Path $keystore)
    $fingerprint = & $keytool -list -v -keystore $keystore -storepass $password -alias $alias 2>$null |
        Select-String 'SHA256:' | Select-Object -First 1
    $ErrorActionPreference = 'Stop'
    if (-not $created -or -not $fingerprint) { Stop-WithError 'keytool could not create the key.' }
    $fingerprint = $fingerprint.ToString().Trim()
    Write-Ok "Key created. Certificate $fingerprint"

    $secrets = [ordered]@{
        RINGSPOT_KEYSTORE_BASE64   = [Convert]::ToBase64String([IO.File]::ReadAllBytes($keystore))
        RINGSPOT_KEYSTORE_PASSWORD = $password
        RINGSPOT_KEY_ALIAS         = $alias
        RINGSPOT_KEY_PASSWORD      = $password
    }

    Write-Host ''
    Write-Host 'Open on GitHub: Settings > Environments > release > Environment secrets > Add environment secret.'
    Write-Host 'For each secret below: press Enter here, then paste the name and the value (Ctrl+V) on GitHub.'
    foreach ($name in $secrets.Keys) {
        Write-Host ''
        Write-Host "Secret name: $name" -ForegroundColor Yellow
        Read-Host 'Press Enter to copy its value to the clipboard' | Out-Null
        Set-Clipboard -Value $secrets[$name]
        Read-Host 'Copied. Paste it on GitHub, save, then press Enter' | Out-Null
    }
    Write-Host ''
    Write-Ok 'All four secrets handed over.'
}
finally {
    Set-Clipboard -Value ' '
    Remove-Item -Recurse -Force $dir -ErrorAction SilentlyContinue
    Write-Ok 'Local key file deleted and clipboard cleared. The key now exists only on GitHub.'
}
