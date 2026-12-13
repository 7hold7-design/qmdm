<#
  telegram-connector.ps1 - запуск нативного коннектора Cline для Telegram.
  Токен - из %USERPROFILE%\.cline\telegram.env (или env TELEGRAM_BOT_TOKEN). Без токена - fail-closed.
  Дефолт: --mode act + инструменты ВКЛЮЧЕНЫ (иначе агент не выполняет команды/отчёты).
  Безопасный режим: -Mode plan -NoTools.

  Выбор режима/инструментов СОХРАНЯЕТСЯ в telegram-connector.cfg.json, чтобы супервизор
  перезапускал коннектор в том же режиме, который выбрал оператор.
#>
param(
  [ValidateSet('plan','act')][string]$Mode,
  [switch]$NoTools,
  [switch]$Stop
)
$ErrorActionPreference = 'Continue'
$logFile = Join-Path $env:USERPROFILE '.cline\telegram-connector.log'
$cfgFile = Join-Path $env:USERPROFILE '.cline\telegram-connector.cfg.json'
function Log([string]$m) { $l=(Get-Date).ToString('s')+' '+$m; try { Add-Content -Path $logFile -Value $l -Encoding UTF8 } catch {}; Write-Output $l }
function Get-Connector { Get-CimInstance Win32_Process -ErrorAction SilentlyContinue | Where-Object { $_.Name -match 'cline|node' -and $_.CommandLine -match 'connect\s+telegram' } }
$cline = (Get-Command cline -ErrorAction SilentlyContinue | Select-Object -First 1 -ExpandProperty Source)
if (-not $cline) { $cline = Join-Path $env:APPDATA 'npm\cline.cmd' }
if (-not (Test-Path $cline)) { Log ('ERROR: cline not found (' + $cline + ')'); exit 3 }
if ($Stop) { & $cline connect --stop telegram | Out-Null; Log 'connector: stop requested'; exit 0 }

# сохранить/прочитать настройки режима
$saved = $null
if (Test-Path $cfgFile) { try { $saved = (Get-Content $cfgFile -Raw) | ConvertFrom-Json } catch {} }
$effMode = if ($PSBoundParameters.ContainsKey('Mode')) { $Mode } elseif ($saved.mode) { [string]$saved.mode } else { 'act' }
$effTools = if ($PSBoundParameters.ContainsKey('NoTools')) { -not $NoTools.IsPresent } elseif ($null -ne $saved.tools) { [bool]$saved.tools } else { $true }

$envFile = Join-Path $env:USERPROFILE '.cline\telegram.env'
$token = $null; $allowed = '732497245'
if (Test-Path $envFile) {
  foreach ($line in (Get-Content $envFile -Encoding UTF8)) {
    if ($line -match '^\s*#' -or $line -notmatch '=') { continue }
    $parts = $line.Split('=', 2); $k = $parts[0].Trim(); $v = $parts[1].Trim()
    if ($k -eq 'TELEGRAM_BOT_TOKEN') { $token = $v }
    if ($k -eq 'TELEGRAM_ALLOWED_USER_ID' -and $v) { $allowed = $v }
  }
}
if (-not $token -and $env:TELEGRAM_BOT_TOKEN) { $token = $env:TELEGRAM_BOT_TOKEN }
if (-not $token) { Log ('ERROR: TELEGRAM_BOT_TOKEN не задан (' + $envFile + ' или setx). Не стартую.'); exit 2 }

@{ mode = $effMode; tools = $effTools; updatedAt = (Get-Date).ToString('s') } | ConvertTo-Json | Set-Content -Path $cfgFile -Encoding UTF8
$toolsArg = if ($effTools) { '--enable-tools' } else { '--no-tools' }
$cwd = 'C:\qmdm'
& $cline connect --stop telegram | Out-Null
Log ('starting: cline connect telegram --cwd ' + $cwd + ' --allowed-user-id ' + $allowed + ' --mode ' + $effMode + ' ' + $toolsArg)
& $cline connect telegram -k $token --cwd $cwd --allowed-user-id $allowed --mode $effMode $toolsArg | Out-Null
Start-Sleep -Seconds 12
if (Get-Connector) { Log ('connector: running (mode=' + $effMode + ', tools=' + $effTools + ')') } else { Log 'WARN: коннектор не обнаружен - см. logs\connectors\telegram\*.log' }