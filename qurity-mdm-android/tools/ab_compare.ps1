#
# ab_compare.ps1 - statistical comparison of two cold-start measurement CSVs (A/B).
# ASCII-only on purpose (Windows PowerShell 5.1 reads .ps1 without BOM as cp1251).
#
# Input: two CSV files produced by tools/coldstart_measure.ps1 (columns: Run, Act, Cfg, Flow, Frame).
# Output: per metric - n, median, mean, p25/p75, min/max and the 95% confidence interval of the
# median computed from order statistics (k = n/2 +- 1.96*sqrt(n)/2), plus a verdict:
#   * confidence intervals do not overlap -> difference IS statistically supported;
#   * they overlap -> no supported difference at this N.
#
param(
    [string]$A = 'C:\qmdm\temp\ab_before.csv',
    [string]$B = 'C:\qmdm\temp\ab_after.csv',
    [string[]]$Metrics = @('Act', 'Cfg', 'Flow')
)

function Load-Vals([string]$path, [string]$metric) {
    if (-not (Test-Path $path)) { return @() }
    $vals = @()
    foreach ($row in (Import-Csv $path)) {
        $v = $row.$metric
        if ($v -match '^\d+$') { $vals += [int]$v }
    }
    return ($vals | Sort-Object)
}

function Stat([int[]]$v) {
    $n = $v.Count
    if ($n -eq 0) { return $null }
    $med = if ($n % 2) { $v[[int](($n - 1) / 2)] } else { [int](($v[$n / 2 - 1] + $v[$n / 2]) / 2) }
    $mean = [int](($v | Measure-Object -Average).Average)
    $p25 = $v[[int][math]::Floor(0.25 * ($n - 1))]
    $p75 = $v[[int][math]::Ceiling(0.75 * ($n - 1))]
    $half = 1.96 * [math]::Sqrt($n) / 2.0
    $kLow = [int][math]::Round($n / 2.0 - $half)
    $kHigh = [int][math]::Round($n / 2.0 + $half)
    if ($kLow -lt 1) { $kLow = 1 }
    if ($kHigh -gt $n) { $kHigh = $n }
    return [pscustomobject]@{
        N = $n; Median = $med; Mean = $mean; P25 = $p25; P75 = $p75
        Min = $v[0]; Max = $v[$n - 1]
        CiLow = $v[$kLow - 1]; CiHigh = $v[$kHigh - 1]
    }
}

Write-Output ("A (before): " + $A)
Write-Output ("B (after) : " + $B)
Write-Output ''

$verdicts = @()
foreach ($m in $Metrics) {
    $va = Load-Vals $A $m
    $vb = Load-Vals $B $m
    $sa = Stat $va
    $sb = Stat $vb
    Write-Output ("=== metric: $m ===")
    if (-not $sa -or -not $sb) {
        Write-Output ("  n/a (A n=" + $va.Count + ", B n=" + $vb.Count + ")")
        continue
    }
    Write-Output ("  before: n=$($sa.N) median=$($sa.Median) mean=$($sa.Mean) p25=$($sa.P25) p75=$($sa.P75) min=$($sa.Min) max=$($sa.Max)  CI95=[$($sa.CiLow); $($sa.CiHigh)]")
    Write-Output ("  after : n=$($sb.N) median=$($sb.Median) mean=$($sb.Mean) p25=$($sb.P25) p75=$($sb.P75) min=$($sb.Min) max=$($sb.Max)  CI95=[$($sb.CiLow); $($sb.CiHigh)]")
    $delta = $sb.Median - $sa.Median
    $overlap = -not (($sb.CiLow -gt $sa.CiHigh) -or ($sa.CiLow -gt $sb.CiHigh))
    if ($overlap) {
        Write-Output ("  delta(median) = $delta ms; CI95 OVERLAP -> difference NOT statistically supported")
        $verdicts += "${m}: no supported difference (delta median $delta ms)"
    } else {
        Write-Output ("  delta(median) = $delta ms; CI95 DO NOT overlap -> difference IS statistically supported")
        $verdicts += "${m}: supported difference (delta median $delta ms)"
    }
    Write-Output ''
}

Write-Output '=== VERDICT ==='
$verdicts | ForEach-Object { Write-Output ("  " + $_) }
