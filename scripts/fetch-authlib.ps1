# Скачивает последний релиз authlib-injector в payload\authlib-injector.jar.
#
# Использование:
#   .\scripts\fetch-authlib.ps1
#   .\scripts\fetch-authlib.ps1 -Version 1.2.7
#
# Требуется интернет и GitHub API (без токена — лимит 60 запросов/час на IP).

[CmdletBinding()]
param(
    [string]$Version = '',
    [string]$Destination = ''
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
if (-not $Destination) {
    $Destination = Join-Path $root 'payload\authlib-injector.jar'
}
New-Item -ItemType Directory -Force -Path (Split-Path -Parent $Destination) | Out-Null

$headers = @{ 'User-Agent' = 'StoneAwakening-Launcher-Build' }

if ($Version) {
    $releaseUrl = "https://api.github.com/repos/yushijinhun/authlib-injector/releases/tags/v$($Version.TrimStart('v'))"
} else {
    $releaseUrl = 'https://api.github.com/repos/yushijinhun/authlib-injector/releases/latest'
}

$old = $ErrorActionPreference
$ErrorActionPreference = 'Continue'
try {
    $release = Invoke-RestMethod -Uri $releaseUrl -Headers $headers -TimeoutSec 60
} catch {
    $ErrorActionPreference = $old
    throw "Не удалось получить информацию о релизе authlib-injector: $($_.Exception.Message)"
}
$ErrorActionPreference = $old

$asset = $release.assets |
    Where-Object { $_.name -match '^authlib-injector-[\d.]+\.jar$' } |
    Select-Object -First 1
if (-not $asset) {
    $names = ($release.assets | ForEach-Object { $_.name }) -join ', '
    throw "В релизе $($release.tag_name) не найден authlib-injector-*.jar. Активы: $names"
}

Write-Host "Скачивание $($asset.name) ($([math]::Round($asset.size / 1KB, 0)) КБ) из релиза $($release.tag_name)..."
$tmp = "$Destination.download"
$ProgressPreference = 'SilentlyContinue'
Invoke-WebRequest -Uri $asset.browser_download_url -Headers $headers -OutFile $tmp -UseBasicParsing -TimeoutSec 180

# Проверяем, что скачался настоящий jar (ZIP-архив с сигнатурой PK).
$bytes = [System.IO.File]::ReadAllBytes($tmp)
if ($bytes.Length -lt 1024 -or $bytes[0] -ne 0x50 -or $bytes[1] -ne 0x4B) {
    Remove-Item $tmp -Force -ErrorAction SilentlyContinue
    throw 'Скачанный файл не является JAR-архивом (нет сигнатуры PK).'
}
Move-Item -Force $tmp $Destination
Write-Host "Сохранено: $Destination ($([math]::Round($bytes.Length / 1KB, 0)) КБ)"
