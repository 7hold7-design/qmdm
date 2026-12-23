<#
  Sends one plain-text notification to the owner Telegram chat via Bot API.

  - Token / recipient are read from env TELEGRAM_BOT_TOKEN / TELEGRAM_ALLOWED_USER_ID
    or from ~/.cline/telegram.env (keys from ADR-017). Values are NEVER printed.
  - Only sendMessage is used (no getUpdates), so the Cline telegram connector
    (single poller per token) does not receive 409 Conflict.
  - ASCII-only on purpose: PowerShell 5.1 reads .ps1 without BOM as cp1251, and the
    message text is passed through -TextFile (UTF-8) to keep Cyrillic intact.
#>
param(
  [string]$Text,
  [string]$TextFile
)
$ErrorActionPreference = 'Stop'

$msg = $Text
if ($TextFile) { $msg = Get-Content -Raw -Encoding UTF8 $TextFile }
if ([string]::IsNullOrWhiteSpace($msg)) { Write-Error 'Empty message'; exit 1 }

$token = $env:TELEGRAM_BOT_TOKEN
$chat = $env:TELEGRAM_ALLOWED_USER_ID
if (-not $token -or -not $chat) {
  $envFile = Join-Path $env:USERPROFILE '.cline\telegram.env'
  if (Test-Path $envFile) {
    foreach ($line in Get-Content -Encoding UTF8 $envFile) {
      if ($line -match '^\s*(TELEGRAM_BOT_TOKEN|TELEGRAM_ALLOWED_USER_ID)\s*=\s*(.+?)\s*$') {
        $key = $Matches[1]; $val = $Matches[2].Trim('"').Trim("'")
        if ($key -eq 'TELEGRAM_BOT_TOKEN') { $token = $val } else { $chat = $val }
      }
    }
  }
}
if (-not $token -or -not $chat) {
  Write-Error 'Telegram is not configured (TELEGRAM_BOT_TOKEN / TELEGRAM_ALLOWED_USER_ID)'
  exit 1
}

$body = @{ chat_id = $chat; text = $msg; disable_web_page_preview = $true } | ConvertTo-Json -Compress
try {
  $resp = Invoke-RestMethod -Method Post -Uri ("https://api.telegram.org/bot{0}/sendMessage" -f $token) `
    -ContentType 'application/json; charset=utf-8' -Body ([Text.Encoding]::UTF8.GetBytes($body))
  if (-not $resp.ok) { Write-Error 'Telegram API returned ok=false'; exit 1 }
  Write-Output 'telegram: sent'
} catch {
  # Never echo the token, even if the exception text contains the request URI.
  $safe = $_.Exception.Message -replace [regex]::Escape($token), '<token>'
  Write-Error ("Telegram send failed: " + $safe)
  exit 1
}
