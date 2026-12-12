<#
  rotate-cline-logs.ps1 - ротация логов Cline CLI (R9, plan-telegram-autonomous.md).

  ВАЖНО: файлы, ОТКРЫТЫЕ долгоживущим процессом (hub-daemon.log держит hub,
  cline.log - активная CLI-сессия), переименовывать НЕЛЬЗЯ: переименование
  переключает запись в архив и "раскалывает" лог. Поэтому такие файлы
  ПРОПУСКАЮТСЯ с предупреждением, а ротация применяется только к незанятым.

  По умолчанию DRY-RUN. Реальная ротация: -Apply.
  Для hub-daemon.log средство: cline hub upgrade (drain+restart; переоткрывает файл).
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
function Test-Held([string]$p) {
  try { $fs = [IO.File]::Open($p, 'Open', 'ReadWrite', 'None'); $fs.Close(); return $false }
  catch { return $true }
}
$files = Get-ChildItem $logDir -File -Recurse -Include *.log,*.jsonl -ErrorAction SilentlyContinue | Where-Object { $_.Length -gt $max }
if (-not $files) { Write-Output 'nothing to rotate'; exit 0 }
foreach ($f in $files) {
  $mb = [math]::Round($f.Length/1MB, 1)
  if (Test-Held $f.FullName) {
    Write-Output ('SKIP (held by a running process): ' + $f.Name + ' (' + $mb + ' MB) - needs process restart (hub: cline hub upgrade)')
    continue
  }
  Write-Output ('rotate: ' + $f.Name + ' (' + $mb + ' MB)')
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