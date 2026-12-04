# Checks the project for personal data before a push (SPEC 11.1): e-mail addresses, Bluetooth
# addresses, coordinates, and the entries of an optional private list (your real Wi-Fi names, place
# names, device names ...). That list is scripts\private-patterns.txt: one text per line, not case
# sensitive, lines starting with # are ignored. It is in .gitignore and never leaves the PC.
# Images cannot be checked: look at screenshots yourself.
# Exit code 0 = clean, 1 = something found.
. (Join-Path $PSScriptRoot 'common.ps1')
Set-Location $RingSpot.Root

$skipDirs = '\\(\.git|\.gradle|\.kotlin|\.idea|build|dist|poc|captures)(\\|$)'
$skipFiles = '\.(png|jpg|jpeg|webp|jar|keystore|jks|p12)$|\\private-patterns\.txt$'
$files = Get-ChildItem -Recurse -File -Force | Where-Object {
    $_.FullName.Substring($RingSpot.Root.Length) -notmatch $skipDirs -and $_.FullName -notmatch $skipFiles
}

# Placeholders that may appear in tests and docs.
$allowed = @('00:11:22:33:44:55', 'AA:BB:CC:DD:EE:FF')
$patterns = [ordered]@{
    'e-mail address'    = '[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}'
    'Bluetooth address' = '\b([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}\b'
    'coordinates'       = '-?\b\d{1,2}\.\d{4,}\s*[,;]\s*-?\d{1,3}\.\d{4,}\b'
}
$privateFile = Join-Path $PSScriptRoot 'private-patterns.txt'
$private = @()
if (Test-Path $privateFile) {
    $private = Get-Content $privateFile -Encoding UTF8 | ForEach-Object { $_.Trim() } | Where-Object { $_ -and -not $_.StartsWith('#') }
}

Write-Step "Checking $($files.Count) files for personal data"
$found = 0
foreach ($file in $files) {
    $relative = $file.FullName.Substring($RingSpot.Root.Length + 1)
    $lines = @(Get-Content $file.FullName -Encoding UTF8 -ErrorAction SilentlyContinue)
    for ($i = 0; $i -lt $lines.Count; $i++) {
        $line = [string]$lines[$i]
        foreach ($name in $patterns.Keys) {
            foreach ($m in [regex]::Matches($line, $patterns[$name])) {
                # Kotlin labels like this@name look like e-mail addresses.
                if ($allowed -notcontains $m.Value -and $m.Value -notmatch '^(this|return|break|continue|super)@') {
                    Write-Host "    $relative`:$($i + 1): $name" -ForegroundColor Yellow
                    $found++
                }
            }
        }
        foreach ($p in $private) {
            if ($line.IndexOf($p, [StringComparison]::OrdinalIgnoreCase) -ge 0) {
                # The match itself is not printed, so it does not end up in a CI log either.
                Write-Host "    $relative`:$($i + 1): entry of private-patterns.txt" -ForegroundColor Yellow
                $found++
            }
        }
    }
}

if ($found -gt 0) { Stop-WithError "$found possible personal data found. Remove it before pushing." }
if (-not (Test-Path $privateFile)) {
    Write-Host '    Note: scripts\private-patterns.txt does not exist; only the general patterns were checked.'
}
Write-Ok 'No personal data found.'
exit 0
