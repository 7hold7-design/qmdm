# tools/bump-version.ps1
#
# Bump the Qurity MDM product version (SemVer) in the single source of truth and
# its build-context mirrors. ASCII-only on purpose: PowerShell 5.1 reads a .ps1
# file without BOM as cp1251, and non-ASCII text breaks script parsing.
#
# See memory-bank/adr-028-product-versioning.md and CHANGELOG.md.
#
# Usage:
#   powershell -ExecutionPolicy Bypass -File tools\bump-version.ps1 -Version 5.27.0
#   powershell -ExecutionPolicy Bypass -File tools\bump-version.ps1 -Part minor
#
# Writes UTF-8 WITHOUT BOM (a BOM would corrupt Java .properties parsing).
[CmdletBinding(DefaultParameterSetName = 'Explicit')]
param(
    [Parameter(ParameterSetName = 'Explicit', Mandatory = $true, Position = 0)]
    [string]$Version,

    [Parameter(ParameterSetName = 'Part', Mandatory = $true)]
    [ValidateSet('major', 'minor', 'patch')]
    [string]$Part
)

$ErrorActionPreference = 'Stop'

$root      = Split-Path -Parent $PSScriptRoot               # repo root (script lives in tools/)
$canonical = Join-Path $root 'version.properties'
$mirrors   = @(
    (Join-Path $root 'backend\version.properties'),
    (Join-Path $root 'frontend\version.properties')
)
$utf8NoBom = New-Object System.Text.UTF8Encoding($false)

function Read-Version([string]$file) {
    if (-not (Test-Path -LiteralPath $file)) { throw "File not found: $file" }
    foreach ($line in Get-Content -LiteralPath $file) {
        if ($line -match '^\s*version\s*=\s*(.+?)\s*$') { return $Matches[1] }
    }
    throw "version= not found in $file"
}

function Set-Version([string]$file, [string]$value) {
    $lines = @(Get-Content -LiteralPath $file)
    $out = New-Object System.Collections.Generic.List[string]
    $done = $false
    foreach ($line in $lines) {
        if (-not $done -and $line -match '^\s*version\s*=') {
            $out.Add("version=$value"); $done = $true
        } else {
            $out.Add($line)
        }
    }
    if (-not $done) { $out.Add("version=$value") }
    [System.IO.File]::WriteAllText($file, (($out -join "`n") + "`n"), $utf8NoBom)
}

if ($PSCmdlet.ParameterSetName -eq 'Explicit') {
    if ($Version -notmatch '^\d+\.\d+\.\d+$') {
        throw "Invalid version '$Version' (expected MAJOR.MINOR.PATCH)"
    }
    $new = $Version
} else {
    $cur = Read-Version $canonical
    if ($cur -notmatch '^(\d+)\.(\d+)\.(\d+)$') { throw "Current version '$cur' is not SemVer" }
    $major = [int]$Matches[1]; $minor = [int]$Matches[2]; $patch = [int]$Matches[3]
    switch ($Part) {
        'major' { $major++; $minor = 0; $patch = 0 }
        'minor' { $minor++; $patch = 0 }
        'patch' { $patch++ }
    }
    $new = "$major.$minor.$patch"
}

Set-Version $canonical $new
foreach ($m in $mirrors) { if (Test-Path -LiteralPath $m) { Set-Version $m $new } }

$p = $new.Split('.')
$vcode = ([int]$p[0]) * 1000000 + ([int]$p[1]) * 1000 + ([int]$p[2])

Write-Host "Product version -> $new (android versionCode = $vcode)"
Write-Host "Updated: version.properties, backend/version.properties, frontend/version.properties"
Write-Host ""
Write-Host "Release checklist (see adr-028):"
Write-Host "  1) add a CHANGELOG.md entry for $new"
Write-Host "  2) rebuild:  :app:assembleMasterRelease  (+ helper if changed)"
Write-Host "  3) run on the test device RF8N90KMN9J"
Write-Host "  4) upload APK to the panel (/api/files/upload-apk-info + POST /api/applications/{id}/versions)"
Write-Host "  5) deploy backend + frontend"
Write-Host "  6) git tag -a v$new"
