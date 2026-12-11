#
# gen_baseline_profile.ps1 - generate app/src/main/baseline-prof.txt (Baseline Profile)
# Qurity MDM Android client. ASCII-only on purpose: Windows PowerShell 5.1 reads .ps1
# files without BOM as cp1251, so non-ASCII comments/strings can break the parser.
#
# Why a generator instead of a hand-written file: profile lines carry EXACT method
# descriptors ("<class>;-><method>(<params>)<return>"). A wrong signature does NOT fail
# the build - the rule is silently ignored and the "optimization" becomes a no-op.
# So signatures are taken from the real class files (javac intermediates) via javap.
#
# File format (source of truth: com.android.tools.profgen / HumanReadableProfile.kt in AGP):
#   * lines starting with '#' are comments (skipped);
#   * class rule: NO flags, descriptor only - "Lpkg/Class;" (implies STARTUP).
#     Flags on a class rule = parse error = BUILD FAILURE;
#   * method rule: flags are MANDATORY - H(hot)/S(tartup)/P(ost-startup), then descriptor:
#       HSPLkz/qurity/mdm/launcher/ui/MainActivity;->onCreate(Landroid/os/Bundle;)V
#     ('L' is not a flag: it starts the class descriptor.)
#
# Usage:  powershell -NoProfile -ExecutionPolicy Bypass -File tools\gen_baseline_profile.ps1
#
param(
    [string]$Root = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path,
    [string]$Out  = '',
    [string]$Javap = 'C:\Program Files\Java\jdk-21.0.11\bin\javap.exe'
)

if (-not $Out) { $Out = Join-Path $Root 'app\src\main\baseline-prof.txt' }
$cp = Join-Path $Root 'app\build\intermediates\javac\masterRelease\classes'

if (-not (Test-Path $Javap)) { Write-Error "javap not found: $Javap"; exit 2 }
if (-not (Test-Path $cp))    { Write-Error "compiled classes not found: $cp (run :app:compileMasterReleaseJavaWithJavac first)"; exit 3 }

# Classes on the kiosk cold-start path (from the real launch log of RF8N90KMN9J):
# process -> MainActivity.onCreate -> RemoteLogger/DB -> CertInstaller -> workers -> ConfigUpdater.
$classes = @(
    'kz.qurity.mdm.launcher.ui.MainActivity',
    'kz.qurity.mdm.launcher.util.RemoteLogger',
    'kz.qurity.mdm.launcher.util.StorageHelper',
    'kz.qurity.mdm.launcher.util.CrashLoopProtection',
    'kz.qurity.mdm.launcher.util.Utils',
    'kz.qurity.mdm.launcher.util.InstallUtils',
    'kz.qurity.mdm.launcher.util.SettingsHelper',
    'kz.qurity.mdm.launcher.util.DeviceInfoProvider',
    'kz.qurity.mdm.launcher.db.DatabaseHelper',
    'kz.qurity.mdm.launcher.helper.CertInstaller',
    'kz.qurity.mdm.launcher.helper.ConfigUpdater',
    'kz.qurity.mdm.launcher.helper.SettingsHelper',
    'kz.qurity.mdm.launcher.worker.PushNotificationWorker',
    'kz.qurity.mdm.launcher.worker.ScheduledAppUpdateWorker',
    'kz.qurity.mdm.launcher.worker.RemoteLogWorker',
    'kz.qurity.mdm.launcher.pro.worker.DetailedInfoWorker',
    'kz.qurity.mdm.launcher.server.ServerServiceKeeper'
)

$lines = New-Object 'System.Collections.Generic.List[string]'
$lines.Add('# Baseline Profile - kiosk cold start (see memory-bank/plan-baseline-profile.md).')
$lines.Add('# GENERATED FILE - do not edit by hand: tools/gen_baseline_profile.ps1')
$lines.Add('# Format: class rule "Lpkg/Class;" (no flags); method rule "HSPLpkg/Class;->m(args)ret".')
$lines.Add('')

$total = 0
$missing = @()
foreach ($c in $classes) {
    $txt = & $Javap -p -s -classpath $cp $c 2>$null
    if (-not $txt -or (($txt -join ' ') -match 'Error:')) { $missing += $c; continue }

    $clsDesc = 'L' + ($c -replace '\.', '/') + ';'
    $methods = New-Object 'System.Collections.Generic.List[string]'
    $prev = $null
    foreach ($l in $txt) {
        if ($l -match '^\s*descriptor:\s*(\S+)\s*$') {
            $desc = $Matches[1]
            if ($prev -and ($prev -match '([^\s]+)\(')) {
                $mName = $Matches[1]
                if ($prev -match 'static\s+\{\}') { $mName = '<clinit>' }
                elseif ($mName -match '\.') { $mName = '<init>' }
                if ($prev -notmatch '\sabstract\s') {
                    $methods.Add("HSP${clsDesc}->${mName}${desc}")
                }
            }
        }
        $prev = $l
    }

    if ($methods.Count -eq 0) { $missing += "$c (no methods parsed)"; continue }
    $lines.Add($clsDesc)                       # class rule: NO flags (flags would break the build)
    $sorted = $methods | Sort-Object -Unique
    foreach ($m in $sorted) { $lines.Add($m) }
    $lines.Add('')
    Write-Output ("$c : " + $sorted.Count + ' methods')
    $total += $sorted.Count
}

$nonNull = @($lines | Where-Object { $_ -ne $null })
[IO.File]::WriteAllLines($Out, $nonNull, (New-Object Text.UTF8Encoding($false)))

Write-Output ''
Write-Output ("classes: " + $classes.Count + ", methods in profile: " + $total)
if ($missing.Count) { Write-Output ('SKIPPED: ' + ($missing -join ', ')) }
Write-Output ("written: " + $Out + ' (' + (Get-Item $Out).Length + ' bytes)')
