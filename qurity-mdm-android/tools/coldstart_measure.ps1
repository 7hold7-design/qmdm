#
# coldstart_measure.ps1 — замер холодного старта киоска Qurity MDM (RF8N90KMN9J)
#
# Зачем отдельный скрипт: киоск в lock task + Device Owner, поэтому `am start -W` НЕ даёт
# холодный старт («intent delivered to currently running top-most instance», TotalTime: 0),
# а `am force-stop` киоск не убивает. Рабочий способ — убить процесс через root (Magisk),
# после чего система сама поднимает HOME-киоск заново (проверено: pid меняется).
#
# Метрики (все — из одного окна logcat, время маркеров):
#   proc->activity : Start proc  →  QurityMDM «MainActivity started»      (инициализация процесса)
#   proc->config   : Start proc  →  QurityMDM «Updating configuration…»   (ранняя инициализация)
#   proc->frame    : Start proc  →  ActivityTaskManager «Displayed …»     (первый кадр; ЕСТЬ НЕ ВСЕГДА)
#
# ВАЖНО: киоск гасит экран по таймауту через ~2 c (политика timeout клиента),
# поэтому после kill скрипт будит экран (KEYCODE_WAKEUP) — иначе первого кадра не будет.
#
param(
    [int]$Runs = 5,
    [string]$OutFile = ''
)

$adb = 'C:\Users\Alexandr\AppData\Local\Android\Sdk\platform-tools\adb.exe'
$pkg = 'kz.qurity.mdm.launcher'

function Get-Ts([string]$line) {
    if ($line -match '(\d{2}):(\d{2}):(\d{2})\.(\d{3})') {
        return ([int]$Matches[1] * 3600000 + [int]$Matches[2] * 60000 + [int]$Matches[3] * 1000 + [int]$Matches[4])
    }
    return $null
}

$rows = @()
for ($i = 1; $i -le $Runs; $i++) {
    $p = ((& $adb shell pidof $pkg 2>$null) | Out-String).Trim()
    $cmd = "kill -9 $p"
    $b64 = [Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes($cmd))
    & $adb shell "echo $b64 | base64 -d > /data/local/tmp/qkill.sh" 2>$null | Out-Null
    & $adb logcat -c 2>$null | Out-Null
    & $adb shell "su -c 'sh /data/local/tmp/qkill.sh'" 2>$null | Out-Null
    & $adb shell input keyevent KEYCODE_WAKEUP 2>$null | Out-Null
    # После kill процесс мёртв, поэтому am start даёт НАСТОЯЩИЙ холодный старт
    # (без kill он отвечал бы "intent delivered to currently running top-most instance").
    & $adb shell am start -n "$pkg/.ui.MainActivity" 2>$null | Out-Null
    Start-Sleep -Seconds 9

    $log = & $adb logcat -d -v time 2>$null
    $lStart  = ($log | Select-String 'Start proc .*kz\.qurity\.mdm\.launcher' | Select-Object -First 1).Line
    $lAct    = ($log | Select-String 'QurityMDM.*MainActivity started' | Select-Object -First 1).Line
    $lCfg    = ($log | Select-String 'QurityMDM.*Updating configuration in startLauncher' | Select-Object -First 1).Line
    $lFlow   = ($log | Select-String 'QurityMDM.*Update flow completed' | Select-Object -First 1).Line
    $lFrame  = ($log | Select-String 'Displayed kz\.qurity\.mdm\.launcher' | Select-Object -First 1).Line
    $newPid  = ((& $adb shell pidof $pkg 2>$null) | Out-String).Trim()

    $tStart = Get-Ts $lStart; $tAct = Get-Ts $lAct; $tCfg = Get-Ts $lCfg; $tFrame = Get-Ts $lFrame; $tFlow = Get-Ts $lFlow
    $dAct = $null; $dCfg = $null; $dFrm = $null; $dFlow = $null
    if ($tStart -and $tAct) { $dAct = $tAct - $tStart }
    if ($tStart -and $tCfg) { $dCfg = $tCfg - $tStart }
    if ($tStart -and $tFrame) { $dFrm = $tFrame - $tStart }
    if ($tStart -and $tFlow) { $dFlow = $tFlow - $tStart }
    $sAct = 'n/a'; $sCfg = 'n/a'; $sFrm = 'n/a'; $sFlow = 'n/a'
    if ($null -ne $dAct) { $sAct = "$dAct ms" }
    if ($null -ne $dCfg) { $sCfg = "$dCfg ms" }
    if ($null -ne $dFrm) { $sFrm = "$dFrm ms" }
    if ($null -ne $dFlow) { $sFlow = "$dFlow ms" }

    Write-Output ("run$i  pid $p -> $newPid | proc->activity: $sAct | proc->config: $sCfg | proc->flow: $sFlow | proc->frame: $sFrm")

    $rows += [pscustomobject]@{ Run = $i; Act = $dAct; Cfg = $dCfg; Flow = $dFlow; Frame = $dFrm }
}

function Stats($vals) {
    $v = @($vals | Where-Object { $null -ne $_ } | Sort-Object)
    if ($v.Count -eq 0) { return 'n/a' }
    $med = if ($v.Count % 2) { $v[[int](($v.Count - 1) / 2)] } else { [int](($v[$v.Count / 2 - 1] + $v[$v.Count / 2]) / 2) }
    return ("median=$med ms  min=$($v[0])  max=$($v[-1])  n=$($v.Count)")
}

Write-Output ''
Write-Output '=== ИТОГО ==='
Write-Output ('proc->activity : ' + (Stats $rows.Act))
Write-Output ('proc->config   : ' + (Stats $rows.Cfg))
Write-Output ('proc->flow     : ' + (Stats $rows.Flow))
Write-Output ('proc->frame    : ' + (Stats $rows.Frame))
if ($OutFile) { $rows | Export-Csv -Path $OutFile -NoTypeInformation -Encoding UTF8; Write-Output ("csv: $OutFile") }
