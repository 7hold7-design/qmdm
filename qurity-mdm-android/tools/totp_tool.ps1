#
# totp_tool.ps1 - independent TOTP (RFC 6238) implementation for device verification.
# ASCII-only (Windows PowerShell 5.1 reads .ps1 without BOM as cp1251).
#
# Used to verify the Android client end-to-end without a phone: read the Base32 secret
# from the app's enrollment dialog (uiautomator dump), compute the code here, type it in.
# Also cross-checks RFC 6238 Appendix B vectors with an implementation independent of our Java code.
#
param(
    [string]$Secret = '',
    [string]$Algorithm = 'SHA256',
    [int]$Digits = 6,
    [int]$StepSeconds = 30,
    [long]$AtTime = -1,
    [switch]$SelfTest
)

function ConvertFrom-Base32([string]$value) {
    $alphabet = 'ABCDEFGHIJKLMNOPQRSTUVWXYZ234567'
    $s = ($value -replace '[\s=-]', '').ToUpperInvariant()
    $bits = 0; $buffer = 0; $out = New-Object System.Collections.Generic.List[byte]
    foreach ($ch in $s.ToCharArray()) {
        $idx = $alphabet.IndexOf($ch)
        if ($idx -lt 0) { throw "bad base32 char: $ch" }
        $buffer = ($buffer -shl 5) -bor $idx
        $bits += 5
        if ($bits -ge 8) {
            $bits -= 8
            $out.Add([byte](($buffer -shr $bits) -band 0xFF))
        }
    }
    return $out.ToArray()
}

function Get-TotpCode([byte[]]$key, [long]$timeSeconds, [int]$step, [int]$digits, [string]$algorithm) {
    $counter = [long][math]::Floor($timeSeconds / $step)
    $msg = New-Object byte[] 8
    for ($i = 7; $i -ge 0; $i--) { $msg[$i] = [byte]($counter -band 0xFF); $counter = $counter -shr 8 }
    if ($algorithm -eq 'SHA1') { $hmac = New-Object System.Security.Cryptography.HMACSHA1 }
    else { $hmac = New-Object System.Security.Cryptography.HMACSHA256 }
    $hmac.Key = $key
    $hash = $hmac.ComputeHash($msg)
    $offset = $hash[$hash.Length - 1] -band 0x0F
    $binary = (($hash[$offset] -band 0x7F) -shl 24) -bor (($hash[$offset + 1] -band 0xFF) -shl 16) -bor `
              (($hash[$offset + 2] -band 0xFF) -shl 8) -bor ($hash[$offset + 3] -band 0xFF)
    $mod = [math]::Pow(10, $digits)
    $code = [int]($binary % $mod)
    return $code.ToString().PadLeft($digits, '0')
}

if ($SelfTest) {
    # RFC 6238, Appendix B: 8-digit vectors (8 digits, 30 s step)
    $sha1Key = [Text.Encoding]::ASCII.GetBytes('12345678901234567890')
    $sha256Key = [Text.Encoding]::ASCII.GetBytes('12345678901234567890123456789012')
    $cases = @(
        @{ T = 59L;          Sha1 = '94287082'; Sha256 = '46119246' },
        @{ T = 1111111109L;  Sha1 = '07081804'; Sha256 = '68084774' },
        @{ T = 1111111111L;  Sha1 = '14050471'; Sha256 = '67062674' },
        @{ T = 1234567890L;  Sha1 = '89005924'; Sha256 = '91819424' },
        @{ T = 2000000000L;  Sha1 = '69279037'; Sha256 = '90698825' },
        @{ T = 20000000000L; Sha1 = '65353130'; Sha256 = '77737706' }
    )
    $fail = 0
    foreach ($c in $cases) {
        $a = Get-TotpCode $sha1Key $c.T 30 8 'SHA1'
        $b = Get-TotpCode $sha256Key $c.T 30 8 'SHA256'
        $okA = ($a -eq $c.Sha1); $okB = ($b -eq $c.Sha256)
        if (-not $okA -or -not $okB) { $fail++ }
        Write-Output ("T={0} SHA1={1}({2}) SHA256={3}({4})" -f $c.T, $a, $(if($okA){'ok'}else{'FAIL'}), $b, $(if($okB){'ok'}else{'FAIL'}))
    }
    Write-Output ("self-test failures: $fail")
    exit $fail
}

if ($Secret) {
    $key = ConvertFrom-Base32 $Secret
    $time = if ($AtTime -ge 0) { $AtTime } else { [long][math]::Floor([DateTimeOffset]::UtcNow.ToUnixTimeSeconds()) }
    $code = Get-TotpCode $key $time $StepSeconds $Digits $Algorithm
    Write-Output ("secretLen=" + $key.Length + " time=$time algorithm=$Algorithm code=$code")
} else {
    Write-Output 'usage: -Secret <BASE32> | -SelfTest'
}
