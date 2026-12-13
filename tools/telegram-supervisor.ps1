<#
  telegram-supervisor.ps1 - держит нативный Telegram-коннектор Cline живым.
  Режим/инструменты берёт из telegram-connector.cfg.json (что выбрал оператор), иначе act+tools.
  Запускается Scheduled Task QMDM-TelegramConnector (at logon, unlimited, restart-on-failure).
#>
param([int]$IntervalSec = 60)
$logFile = Join-Path $env:USERPROFILE '.cline\telegram-connector.log'
$cfgFile = Join-Path $env:USERPROFILE '.cline\telegram-connector.cfg.json'
function Log([string]$m) { $l=(Get-Date).ToString('s')+' '+$m; try { Add-Content -Path $logFile -Value $l -Encoding UTF8 } catch {} }
function Get-Connector { Get-CimInstance Win32_Process -ErrorAction SilentlyContinue | Where-Object { $_.Name -match 'cline|node' -and $_.CommandLine -match 'connect\s+telegram' } }
function Get-Desired {
  $m = 'act'; $t = $true
  if (Test-Path $cfgFile) { try { $c = (Get-Content $cfgFile -Raw) | ConvertFrom-Json; if ($c.mode) { $m = [string]$c.mode }; if ($null -ne $c.tools) { $t = [bool]$c.tools } } catch {} }
  return @{ mode = $m; tools = $t }
}
$wrapper = 'C:\qmdm\tools\telegram-connector.ps1'
if (-not (Test-Path $wrapper)) { Log 'ERROR: wrapper not found'; exit 3 }
Log ('supervisor started (interval=' + $IntervalSec + 's)')
$warned = $false
while ($true) {
  if (-not (Get-Connector)) {
    $d = Get-Desired
    $extra = if ($d.tools) { @() } else { @('-NoTools') }
    Log ('supervisor: connector not running -> starting (mode=' + $d.mode + ', tools=' + $d.tools + ')')
    & powershell.exe -NoProfile -ExecutionPolicy Bypass -File $wrapper -Mode $d.mode @extra | Out-Null
    Start-Sleep -Seconds 12
    if (Get-Connector) { Log 'supervisor: connector up'; $warned = $false }
    elseif (-not $warned) { Log 'supervisor: WARN connector still down'; $warned = $true }
  } else { $warned = $false }
  Start-Sleep -Seconds $IntervalSec
}