<#
  telegram-connector.ps1 - автономный запуск нативного коннектора Cline для Telegram.
  Решение: memory-bank/adr-017-telegram-autonomous.md; план: memory-bank/plan-telegram-autonomous.md.

  Токен берется из %USERPROFILE%\.cline\telegram.env либо из переменной окружения
  TELEGRAM_BOT_TOKEN (User/Machine). Значение НИКОГДА не печатается и не логируется.
  Без токена - fail-closed (не стартуем; пишем причину в лог; код выхода 2).

  Дефолт: --mode plan --no-tools (безопасно). Переключение: -Mode act.
#>
param(
  [ValidateSet('plan','act')][string]$Mode = 'plan',
  [switch]$Stop
)
$ErrorActionPreference = 'Continue'
$logFile = Join-Path $env:USERPROFILE '.cline\telegram-connector.log'
function Log([string]$m) {
  $line = (Get-Date).ToString('s') + ' ' + $m
  try { Add-Content -Path $logFile -Value $line -Encoding UTF8 } catch {}
  Write-Output $line
}

# --- определить cline ---
$cline = (Get-Command cline -ErrorAction SilentlyContinue | Select-Object -First 1 -ExpandProperty Source)
if (-not $cline) { $cline = Join-Path $env:APPDATA 'npm\cline.cmd' }
if (-not (Test-Path $cline)) { Log ('ERROR: cline not found (' + $cline + ')'); exit 3 }

if ($Stop) { & $cline connect --stop telegram | Out-Null; Log 'connector: stop requested'; exit 0 }

# --- прочитать .env (значения не печатаем) ---
$envFile = Join-Path $env:USERPROFILE '.cline\telegram.env'
$token = $null
$allowed = '732497245'
if (Test-Path $envFile) {
  foreach ($line in (Get-Content $envFile -Encoding UTF8)) {
    if ($line -match '^\s*#' -or $line -notmatch '=') { continue }
    $parts = $line.Split('=', 2)
    $k = $parts[0].Trim(); $v = $parts[1].Trim()
    if ($k -eq 'TELEGRAM_BOT_TOKEN') { $token = $v }
    if ($k -eq 'TELEGRAM_ALLOWED_USER_ID' -and $v) { $allowed = $v }
  }
}
if (-not $token -and $env:TELEGRAM_BOT_TOKEN) { $token = $env:TELEGRAM_BOT_TOKEN }

if (-not $token) {
  Log ('ERROR: TELEGRAM_BOT_TOKEN не задан. Заполните ' + $envFile + ' или выполните setx TELEGRAM_BOT_TOKEN "<TOKEN>". Не стартую.')
  exit 2
}

$cwd = 'C:\qmdm'
# идемпотентно: снять прежний коннектор, затем стартовать в нужном режиме
& $cline connect --stop telegram | Out-Null
Log ('starting: cline connect telegram --cwd ' + $cwd + ' --allowed-user-id ' + $allowed + ' --mode ' + $Mode + ' --no-tools')
& $cline connect telegram -k $token --cwd $cwd --allowed-user-id $allowed --mode $Mode --no-tools | Out-Null

# --- проверить факт запуска (без вывода токена) ---
Start-Sleep -Seconds 3
$proc = Get-CimInstance Win32_Process -Filter "Name='node.exe'" -ErrorAction SilentlyContinue | Where-Object { $_.CommandLine -match 'cline.*connect.*telegram' }
if ($proc) { Log ('connector: running (mode=' + $Mode + ', tools=off)') } else { Log 'WARN: процесс коннектора не обнаружен - проверьте cline hub status / cline.log' }