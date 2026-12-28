# Сборка установщика StoneAwakening для Windows (Inno Setup 6).
#
# Что делает скрипт:
#   1. Вызывает scripts\package.ps1 (если не указан -SkipPackage) — получает dist\StoneAwakening\.
#   2. Проверяет наличие Inno Setup (ISCC.exe).
#   3. Компилирует installer\StoneAwakening.iss: к app-image добавляются готовые
#      assets\, libraries\, versions\ и authlib-injector.jar из папки payload\ (если они там есть).
#   4. Результат: dist\installer\StoneAwakening-Setup-<версия>.exe
#      (установка per-user в %APPDATA%\StoneAwakening, без прав администратора).
#
# Версия берётся из pom.xml (единственный источник версии).
#
# Примеры:
#   .\scripts\build-installer.ps1
#   .\scripts\build-installer.ps1 -SkipPackage -Iscc "C:\Program Files (x86)\Inno Setup 6\ISCC.exe"
#   .\scripts\build-installer.ps1 -SkipPackage -AppDir "C:\path\to\StoneAwakening"

[CmdletBinding()]
param(
    [string]$Version = '',
    [string]$Iscc = '',
    [switch]$SkipPackage,
    [string]$JavaHome = '',
    [string]$Mvn = '',
    [string]$AppDir = ''
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root

function Get-PomVersion {
    [xml]$pom = Get-Content (Join-Path $root 'pom.xml') -Raw -Encoding UTF8
    $value = [string]$pom.project.version
    if (-not $value) { throw 'В pom.xml не указана версия проекта' }
    return $value.Trim()
}

$pomVersion = Get-PomVersion
if (-not $Version) {
    $Version = $pomVersion
} elseif ($Version -ne $pomVersion) {
    throw "Версия -Version $Version не совпадает с версией в pom.xml ($pomVersion). Обновите pom.xml — это единственный источник версии."
}

function Write-Step([string]$text) {
    Write-Host ''
    Write-Host "==> $text" -ForegroundColor Cyan
}

function Invoke-Native {
    param(
        [Parameter(Mandatory = $true)][string]$FilePath,
        [string[]]$Arguments = @()
    )
    $old = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try {
        & $FilePath @Arguments 2>&1 | ForEach-Object { Write-Host $_ }
        return $LASTEXITCODE
    } finally {
        $ErrorActionPreference = $old
    }
}

function Find-Iscc {
    if ($Iscc) {
        if (Test-Path $Iscc) { return (Resolve-Path $Iscc).Path }
        throw "ISCC.exe не найден по указанному пути: $Iscc"
    }
    $candidates = @(
        'C:\Program Files (x86)\Inno Setup 6\ISCC.exe',
        'C:\Program Files\Inno Setup 6\ISCC.exe',
        (Join-Path $env:LOCALAPPDATA 'Programs\Inno Setup 6\ISCC.exe')
    )
    foreach ($candidate in $candidates) {
        if (Test-Path $candidate) { return $candidate }
    }
    foreach ($name in @('ISCC.exe', 'iscc.exe', 'ISCC')) {
        $cmd = Get-Command $name -ErrorAction SilentlyContinue
        if ($cmd) { return $cmd.Source }
    }
    throw 'Не найден Inno Setup 6 (ISCC.exe). Установите его с https://jrsoftware.org/isdl.php и повторите запуск или укажите -Iscc "путь\к\ISCC.exe".'
}

# ---------------------------------------------------------------------------
# 1. app-image через jpackage
# ---------------------------------------------------------------------------
if (-not $SkipPackage) {
    Write-Step 'Сборка app-image (scripts\package.ps1)...'
    $pkgArgs = @('-NoProfile', '-ExecutionPolicy', 'Bypass', '-File', (Join-Path $root 'scripts\package.ps1'), '-Version', $Version)
    if ($JavaHome) { $pkgArgs += @('-JavaHome', $JavaHome) }
    if ($Mvn) { $pkgArgs += @('-Mvn', $Mvn) }
    $code = Invoke-Native 'powershell' $pkgArgs
    if ($code -ne 0) {
        throw "package.ps1 завершился с кодом $code"
    }
}

if ($AppDir) {
    if (-not (Test-Path $AppDir)) { throw "Папка app-image не найдена: $AppDir" }
    $appDir = (Resolve-Path $AppDir).Path
} else {
    $appDir = Join-Path $root 'dist\StoneAwakening'
}
if (-not (Test-Path (Join-Path $appDir 'StoneAwakening.exe'))) {
    throw "Не найден StoneAwakening.exe в $appDir. Сначала соберите app-image: .\scripts\package.ps1"
}

# ---------------------------------------------------------------------------
# 2. Проверка payload
# ---------------------------------------------------------------------------
$payloadDir = Join-Path $root 'payload'
Write-Step 'Содержимое payload (попадёт в установщик рядом с .exe):'
if (Test-Path (Join-Path $payloadDir 'authlib-injector.jar')) {
    Write-Host '    [x] authlib-injector.jar'
} else {
    Write-Warning '    [ ] authlib-injector.jar — скины в игре не будут работать без него'
}
foreach ($dirName in @('assets', 'libraries', 'versions')) {
    $dir = Join-Path $payloadDir $dirName
    if (Test-Path $dir) {
        $count = (Get-ChildItem $dir -Recurse -File | Measure-Object).Count
        Write-Host "    [x] $dirName\ ($count файлов)"
    } else {
        Write-Warning "    [ ] $dirName\ — не найден; готовые ресурсы Minecraft не будут упакованы"
    }
}

# ---------------------------------------------------------------------------
# 3. Inno Setup
# ---------------------------------------------------------------------------
$isccExe = Find-Iscc
$outputDir = Join-Path $root 'dist\installer'
New-Item -ItemType Directory -Force -Path $outputDir | Out-Null
$iss = Join-Path $root 'installer\StoneAwakening.iss'

Write-Step "Inno Setup: $isccExe"
Write-Step 'Компиляция установщика...'
$isccArgs = @(
    "/DAppVersion=$Version",
    "/DSourceAppDir=$appDir",
    "/DOutputDir=$outputDir",
    "/DPayloadDir=$payloadDir",
    $iss
)
$code = Invoke-Native $isccExe $isccArgs
if ($code -ne 0) {
    throw "ISCC завершился с кодом $code"
}

$setup = Join-Path $outputDir "StoneAwakening-Setup-$Version.exe"
if (-not (Test-Path $setup)) {
    throw "Установщик не найден после компиляции: $setup"
}
$sizeMb = [math]::Round(((Get-Item $setup).Length / 1MB), 1)
Write-Step 'Готово!'
Write-Host "    Установщик: $setup"
Write-Host "    Размер: $sizeMb МБ"
Write-Host '    Установка по умолчанию: %APPDATA%\StoneAwakening (C:\Users\<user>\AppData\Roaming\StoneAwakening), без прав администратора'
