<#
  rotate-cline-logs.ps1 - ротация логов Cline CLI (R9, plan-telegram-autonomous.md).
  Файл больше MaxMB переименовывается в <name>.<i>; держим Keep архивов, старый удаляем.
  По умолчанию DRY-RUN. Реальная ротация: -Apply.
  ВНИМАНИЕ: hub-daemon.log держится процессом. После ротации ПРОВЕРИТЬ, что хаб пишет
  в НОВЫЙ файл; если пишет в архив - нужен перезапуск hub/коннектора (см. план, §10).
#>
param(
  [int]$MaxMB = 10,
  [int]$Keep = 5,
  [switch]$Apply
)
$ErrorActionPreference = 'Stop'
$logDir = Join-Path $env:USERPROFILE '.cline\data\logs'
if (-not (Test-Path $logDir)) { Write-Output ('log dir not found: ' + $logDir); exit 0 }
$max = $MaxMB * 1MB
$files = Get-ChildItem $logDir -File -Recurse -Include *.log,*.jsonl -ErrorAction SilentlyContinue | Where-Object { $_.Length -gt $max }
if (-not $files) { Write-Output 'nothing to rotate'; exit 0 }
foreach ($f in $files) {
  Write-Output ('rotate: ' + $f.Name + ' (' + [math]::Round($f.Length/1MB,1) + ' MB)')
  if (-not $Apply) { continue }
  for ($i = $Keep - 1; $i -ge 1; $i--) {
    $src = ($f.FullName + '.' + $i)
    if (Test-Path $src) {
      if ($i -eq ($Keep - 1)) { Remove-Item $src -Force } else { Move-Item $src ($f.FullName + '.' + ($i+1)) -Force }
    }
  }
  Move-Item $f.FullName ($f.FullName + '.1') -Force
  [System.IO.File]::WriteAllText($f.FullName, '')
}
Write-Output ('done (apply=' + $Apply + ')')