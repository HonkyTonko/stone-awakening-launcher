# Сборка StoneAwakening Launcher в portable app-image через jpackage.
#
# Что делает скрипт:
#   1. Запускает Maven (mvnw.cmd или mvn из PATH): тесты (если не указан -SkipTests) и package.
#   2. Собирает в target\jpackage-input jar лаунчера и runtime-зависимости (JavaFX, Gson).
#   3. Вызывает jpackage из JDK 21 и создаёт dist\StoneAwakening\StoneAwakening.exe
#      со встроенной урезанной runtime (jlink) — Java на компьютере игрока не нужна.
#   4. С флагом -WithPayload копирует рядом с .exe содержимое payload\ (authlib-injector.jar,
#      assets\, libraries\, versions\), чтобы получить полностью автономную портативную сборку.
#
# Версия берётся из pom.xml (единственный источник версии) и передаётся в jpackage.
#
# Примеры:
#   .\scripts\package.ps1
#   .\scripts\package.ps1 -WithPayload
#   .\scripts\package.ps1 -JavaHome "C:\Program Files\Java\jdk-21" -Mvn "C:\tools\apache-maven-3.9.11\bin\mvn.cmd"

[CmdletBinding()]
param(
    [string]$Version = '',
    [string]$JavaHome = '',
    [string]$Mvn = '',
    [switch]$SkipTests,
    [switch]$WithPayload,
    [string]$DistDir = ''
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

# Запуск внешней программы (Maven, jpackage, java) без ложных NativeCommandError
# из-за вывода в stderr в Windows PowerShell 5.1. Возвращает код возврата.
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

function Find-Jdk21 {
    $candidates = @()
    if ($JavaHome) { $candidates += $JavaHome }
    if ($env:JAVA_HOME) { $candidates += $env:JAVA_HOME }
    $candidates += 'C:\Program Files\Java\jdk-21'
    $candidates += 'C:\Program Files\Eclipse Adoptium\jdk-21*'
    $candidates += 'C:\Program Files\Microsoft\jdk-21*'
    $candidates += 'C:\Program Files\Zulu\zulu-21*'
    $candidates += 'C:\Program Files\BellSoft\LibericaJDK-21*'
    foreach ($candidate in $candidates) {
        if (-not $candidate) { continue }
        $dirs = @()
        if ($candidate -match '\*') {
            $dirs = @(Get-ChildItem -Path (Split-Path -Parent $candidate) -Filter (Split-Path -Leaf $candidate) -Directory -ErrorAction SilentlyContinue | Sort-Object Name -Descending)
        } elseif (Test-Path $candidate) {
            $dirs = @(Get-Item $candidate)
        }
        foreach ($dir in $dirs) {
            $jp = Join-Path $dir.FullName 'bin\jpackage.exe'
            $jl = Join-Path $dir.FullName 'bin\jlink.exe'
            if ((Test-Path $jp) -and (Test-Path $jl)) {
                return $dir.FullName
            }
        }
    }
    throw 'Не найден JDK 21 с jpackage.exe и jlink.exe. Установите JDK 21 (например, Oracle JDK 21 или Eclipse Temurin 21) и укажите -JavaHome или JAVA_HOME.'
}

function Find-Maven {
    if ($Mvn) {
        if (Test-Path $Mvn) { return (Resolve-Path $Mvn).Path }
        throw "Указанный Maven не найден: $Mvn"
    }
    $wrapper = Join-Path $root 'mvnw.cmd'
    if (Test-Path $wrapper) { return $wrapper }
    $cmd = Get-Command 'mvn.cmd' -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    $cmd = Get-Command 'mvn' -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    throw 'Не найден Maven. Запустите из корня проекта (там есть mvnw.cmd) или укажите -Mvn путь\к\mvn.cmd.'
}

$javaHomeResolved = Find-Jdk21
$env:JAVA_HOME = $javaHomeResolved
$jpackage = Join-Path $javaHomeResolved 'bin\jpackage.exe'
$maven = Find-Maven

Write-Step "JDK: $javaHomeResolved"
Write-Step "Maven: $maven"

# ---------------------------------------------------------------------------
# 1. Maven-сборка
# ---------------------------------------------------------------------------
$mvnArgs = @('-q')
if ($SkipTests) { $mvnArgs += '-DskipTests' }
$mvnArgs += 'package'
Write-Step 'Сборка Maven (package)...'
$code = Invoke-Native $maven $mvnArgs
if ($code -ne 0) {
    throw "Maven завершился с кодом $code"
}
$appJar = Join-Path $root 'target\stoneawakening-launcher.jar'
if (-not (Test-Path $appJar)) {
    throw "Не найден собранный jar: $appJar"
}

# ---------------------------------------------------------------------------
# 2. Входная папка jpackage: jar лаунчера + runtime-зависимости
# ---------------------------------------------------------------------------
$inputDir = Join-Path $root 'target\jpackage-input'
if (Test-Path $inputDir) { Remove-Item -Recurse -Force $inputDir }
New-Item -ItemType Directory -Force -Path $inputDir | Out-Null
Copy-Item $appJar (Join-Path $inputDir 'stoneawakening-launcher.jar')

Write-Step 'Копирование runtime-зависимостей (JavaFX, Gson)...'
$code = Invoke-Native $maven @('-q', 'dependency:copy-dependencies', "-DoutputDirectory=$inputDir", '-DincludeScope=runtime')
if ($code -ne 0) {
    throw "dependency:copy-dependencies завершился с кодом $code"
}
# Пустые jar-заглушки JavaFX (без classifier -win) не нужны на classpath.
Get-ChildItem $inputDir -Filter '*.jar' |
    Where-Object { $_.Name -ne 'stoneawakening-launcher.jar' -and $_.Length -lt 1024 } |
    Remove-Item -Force

Write-Host '    Состав classpath:'
Get-ChildItem $inputDir -Filter '*.jar' | Sort-Object Name | ForEach-Object {
    Write-Host ("      {0,-44} {1,10:N0} байт" -f $_.Name, $_.Length)
}

# ---------------------------------------------------------------------------
# 3. Иконка
# ---------------------------------------------------------------------------
$icon = Join-Path $root 'installer\StoneAwakening.ico'
if (-not (Test-Path $icon)) {
    Write-Step 'Генерация иконки installer\StoneAwakening.ico...'
    $code = Invoke-Native 'powershell' @('-NoProfile', '-ExecutionPolicy', 'Bypass', '-File', (Join-Path $root 'scripts\make-icon.ps1'))
    if ($code -ne 0) {
        throw "Не удалось сгенерировать иконку (код $code)"
    }
}

# ---------------------------------------------------------------------------
# 4. jpackage --type app-image
# ---------------------------------------------------------------------------
if (-not $DistDir) { $DistDir = Join-Path $root 'dist' }
New-Item -ItemType Directory -Force -Path $DistDir | Out-Null
$appDir = Join-Path $DistDir 'StoneAwakening'
if (Test-Path $appDir) {
    Write-Step "Очистка предыдущей сборки: $appDir"
    Remove-Item -Recurse -Force $appDir
}

# Модули runtime: лаунчер (JavaFX, HTTPS, локальный сервер скинов) и Minecraft 1.21.1 / NeoForge
# (java.management, jdk.naming.dns/java.naming из аргументов NeoForge, jdk.zipfs для Jar-in-Jar).
# Для библиотек в libraries\, резолвящихся как модули (BootstrapLauncher --add-modules ALL-MODULE-PATH):
#   java.scripting + jdk.dynalink — org.openjdk.nashorn (NashornCore);
#   java.compiler, java.instrument — sponge-mixin и log4j-core;
#   java.rmi — log4j-core; java.sql — моды с JDBC/SQL; jdk.charsets — расширенные кодировки;
#   jdk.management — com.sun.management.OperatingSystemMXBean для ModLauncher (TransformationServicesHandler).
# Без них запуск игры падает с FindException: Module ... not found, required by ...
$modules = 'java.base,java.compiler,java.desktop,java.instrument,java.logging,java.management,java.naming,java.net.http,java.rmi,java.scripting,java.sql,java.xml,jdk.charsets,jdk.crypto.ec,jdk.dynalink,jdk.httpserver,jdk.management,jdk.naming.dns,jdk.unsupported,jdk.zipfs'

$jpArgs = @(
    '--type', 'app-image',
    '--name', 'StoneAwakening',
    '--app-version', $Version,
    '--vendor', 'StoneAwakening',
    '--description', 'Minecraft 1.21.1 / NeoForge launcher',
    '--input', $inputDir,
    '--main-jar', 'stoneawakening-launcher.jar',
    '--main-class', 'com.stoneawakening.launcher.LauncherBootstrap',
    '--dest', $DistDir,
    '--add-modules', $modules,
    '--java-options', '-Dfile.encoding=UTF-8',
    '--java-options', '-Dstdout.encoding=UTF-8',
    '--java-options', '-Dstderr.encoding=UTF-8'
)
if (Test-Path $icon) {
    $jpArgs += @('--icon', $icon)
}

Write-Step 'jpackage app-image...'
$code = Invoke-Native $jpackage $jpArgs
if ($code -ne 0) {
    throw "jpackage завершился с кодом $code"
}

$exe = Join-Path $appDir 'StoneAwakening.exe'
if (-not (Test-Path $exe)) {
    throw "jpackage не создал ожидаемый файл: $exe"
}

# jpackage не кладёт в runtime исполняемый файл java.exe, а лаунчеру он нужен для запуска
# Minecraft и установщика NeoForge. Копируем launcher из того же JDK (совместим с jlink-runtime).
$runtimeJava = Join-Path $appDir 'runtime\bin\java.exe'
if (-not (Test-Path $runtimeJava)) {
    Copy-Item (Join-Path $javaHomeResolved 'bin\java.exe') $runtimeJava -Force
}

# ---------------------------------------------------------------------------
# 5. Портативный payload (по желанию)
# ---------------------------------------------------------------------------
if ($WithPayload) {
    $payload = Join-Path $root 'payload'
    if (-not (Test-Path $payload)) {
        throw "Папка payload не найдена: $payload"
    }
    Write-Step 'Копирование payload в app-image (портативный режим)...'
    if (Test-Path (Join-Path $payload 'authlib-injector.jar')) {
        Copy-Item (Join-Path $payload 'authlib-injector.jar') $appDir -Force
    } else {
        Write-Warning 'payload\authlib-injector.jar не найден — скины в игре работать не будут.'
    }
    foreach ($dirName in @('assets', 'libraries', 'versions')) {
        $src = Join-Path $payload $dirName
        if (Test-Path $src) {
            Write-Host "    $dirName -> $appDir\$dirName"
            Copy-Item $src (Join-Path $appDir $dirName) -Recurse -Force
        } else {
            Write-Warning "payload\$dirName не найден — положите готовую папку $dirName в payload\ (см. payload\README.txt)."
        }
    }
}

$sizeMb = [math]::Round(((Get-ChildItem $appDir -Recurse -File | Measure-Object Length -Sum).Sum / 1MB), 1)
Write-Step 'Готово!'
Write-Host "    Приложение: $exe"
Write-Host "    Размер app-image: $sizeMb МБ"
Write-Host '    Проверка запуска: .\dist\StoneAwakening\StoneAwakening.exe'
if (-not $WithPayload) {
    Write-Host '    Для установщика: .\scripts\build-installer.ps1'
    Write-Host '    Для портативной сборки с ресурсами: .\scripts\package.ps1 -WithPayload'
}
