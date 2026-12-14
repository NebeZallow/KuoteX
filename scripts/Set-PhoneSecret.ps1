#requires -Version 7.2
[CmdletBinding()]
param(
    [string]$FirebaseCli = "firebase.cmd"
)

$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest
$root = Split-Path -Parent $PSScriptRoot
$project = (Get-Content -LiteralPath (Join-Path $root 'firebase-applet-config.json') -Raw | ConvertFrom-Json).projectId
if ($project -ne 'gen-lang-client-0641115461') { throw 'Проверьте проект Firebase.' }
$cli = (Get-Command -Name $FirebaseCli -CommandType Application -ErrorAction Stop).Source
$server = (Read-Host 'SMTP-сервер, например smtp.example.com').Trim()
if ($server -notmatch '^[a-zA-Z0-9.-]+$') { throw 'Укажите имя SMTP-сервера без протокола и порта.' }
$port = (Read-Host 'Порт 465 для TLS или 587 для STARTTLS').Trim()
if ($port -notin '465', '587') { throw 'Укажите порт 465 или 587.' }
$scheme = if ($port -eq '465') { 'smtps' } else { 'smtp' }
$mailFrom = (Read-Host 'Подтверждённый адрес отправителя писем').Trim()
if ($mailFrom -notmatch '^[^\s,;<>@]+@[^\s,;<>@]+$') { throw 'Укажите адрес отправителя.' }
$smsFrom = (Read-Host 'Согласованное имя отправителя GreenSMS или Enter').Trim()
$login = (Read-Host 'Логин SMTP').Trim()
if (-not $login) { throw 'Укажите логин SMTP.' }
$oldEncoding = $OutputEncoding
Push-Location -LiteralPath $root
try {
    $OutputEncoding = [System.Text.UTF8Encoding]::new($false)
    $password = Read-Host 'Пароль приложения SMTP' -MaskInput
    $token = (Read-Host 'Новый токен GreenSMS без префикса Bearer' -MaskInput).Trim()
    if (-not $password -or $token -notmatch '^[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+$') {
        throw 'Проверьте пароль и формат токена. Не добавляйте точку в конце.'
    }
    $key = [byte[]]::new(32)
    $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    try { $rng.GetBytes($key) } finally { $rng.Dispose() }
    $secret = @{
        greenToken = $token
        smsFrom = $smsFrom
        mailFrom = $mailFrom
        smtpUrl = '{0}://{1}:{2}@{3}:{4}' -f $scheme, [uri]::EscapeDataString($login), [uri]::EscapeDataString($password), $server, $port
        otpKey = [Convert]::ToBase64String($key)
    } | ConvertTo-Json -Compress
    # Only the CLI reads the secret via stdin. No temporary file or command-line secret.
    $secret | & $cli functions:secrets:set KUOTEX_PHONE --project $project --format json --data-file - --non-interactive
    if ($LASTEXITCODE -ne 0) { throw 'Проверьте результат записи KUOTEX_PHONE в Secret Manager перед повторным запуском.' }
    Write-Host 'Настройки переданы в Secret Manager. Опубликуйте функцию phoneChange.'
} finally {
    Remove-Variable -Name password, token, secret, key -ErrorAction SilentlyContinue
    $OutputEncoding = $oldEncoding
    Pop-Location
}
