<#
  telegram-supervisor.ps1 - держит нативный Telegram-коннектор Cline живым.
  Запускается Scheduled Task QMDM-TelegramConnector (at logon, unlimited, restart-on-failure).
#>
param(
  [ValidateSet('plan','act')][string]$Mode = 'plan',
  [int]$IntervalSec = 60
)
$logFile = Join-Path $env:USERPROFILE '.cline\telegram-connector.log'
function Log([string]$m) { $l=(Get-Date).ToString('s')+' '+$m; try { Add-Content -Path $logFile -Value $l -Encoding UTF8 } catch {} }
function Get-Connector { Get-CimInstance Win32_Process -ErrorAction SilentlyContinue | Where-Object { $_.Name -match 'cline|node' -and $_.CommandLine -match 'connect\s+telegram' } }
$wrapper = 'C:\qmdm\tools\telegram-connector.ps1'
if (-not (Test-Path $wrapper)) { Log 'ERROR: wrapper not found'; exit 3 }
Log ('supervisor started (mode=' + $Mode + ', interval=' + $IntervalSec + 's)')
$warned = $false
while ($true) {
  if (-not (Get-Connector)) {
    Log 'supervisor: connector not running -> starting'
    & powershell.exe -NoProfile -ExecutionPolicy Bypass -File $wrapper -Mode $Mode | Out-Null
    Start-Sleep -Seconds 12
    if (Get-Connector) { Log 'supervisor: connector up'; $warned = $false }
    elseif (-not $warned) { Log 'supervisor: WARN connector still down'; $warned = $true }
  } else { $warned = $false }
  Start-Sleep -Seconds $IntervalSec
}