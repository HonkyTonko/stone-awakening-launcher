# Генерирует manifest.json для репозитория обновлений stone-awakening-updates.
#
# Формат (schema 2):
#   {
#     "schema": 2,
#     "generatedAt": "2026-12-28T18:00:00Z",
#     "launcherVersion": "1.0.1",
#     "launcherDownloadUrl": "https://github.com/.../releases/download/v1.0.1/StoneAwakening-Setup-1.0.1.exe",
#     "launcherSha256": "...",
#     "launcherSize": 31133046,
#     "launcherNotes": "Что нового",
#     "minLauncherVersion": "1.0.0",
#     "filesRevision": "0123456789abcdef",
#     "files": [
#       { "path": "mods/example.jar", "url": "https://raw.githubusercontent.com/.../<commit>/server-files/mods/example.jar", "sha256": "...", "size": 123 }
#     ]
#   }
#
# Скрипт проверяет серверные файлы (разрешённые корни, допустимые имена, .jar/.zip — целые архивы,
# размер до 100 МБ, без .disabled), считает SHA-256 и размер, подставляет URL с привязкой к commit SHA.
# Если содержимое манифеста не изменилось (кроме generatedAt), существующий файл не перезаписывается.
#
# Пример (локально):
#   .\scripts\build-manifest.ps1 -FilesDir .\server-files -Repo BlueScreen120/stone-awakening-updates `
#       -CommitSha (git rev-parse HEAD) -LauncherReleaseFile .\launcher-release.json -Output .\manifest.json

[CmdletBinding()]
param(
    [string]$FilesDir = 'server-files',
    [string]$Repo = 'BlueScreen120/stone-awakening-updates',
    [string]$CommitSha = '',
    [string]$LauncherReleaseFile = 'launcher-release.json',
    [string]$Output = 'manifest.json',
    [string]$LauncherVersion = '',
    [string]$LauncherDownloadUrl = '',
    [string]$LauncherSha256 = '',
    [long]$LauncherSize = 0,
    [string]$LauncherNotes = '',
    [string]$MinLauncherVersion = '',
    [string[]]$Roots = @('mods', 'config', 'kubejs', 'resourcepacks', 'shaderpacks', 'defaultconfigs'),
    [switch]$ValidateOnly
)

$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression.FileSystem

$AllowedRoots = @('mods', 'config', 'kubejs', 'resourcepacks', 'shaderpacks', 'defaultconfigs')
$MaxFileBytes = 100MB
$Invariant = [System.Globalization.CultureInfo]::InvariantCulture

function ConvertTo-JsonString([string]$value) {
    if ($null -eq $value) { $value = '' }
    $sb = New-Object System.Text.StringBuilder
    [void]$sb.Append('"')
    foreach ($ch in $value.ToCharArray()) {
        switch ($ch) {
            '"' { [void]$sb.Append('\"') }
            '\' { [void]$sb.Append('\\') }
            "`b" { [void]$sb.Append('\b') }
            "`f" { [void]$sb.Append('\f') }
            "`n" { [void]$sb.Append('\n') }
            "`r" { [void]$sb.Append('\r') }
            "`t" { [void]$sb.Append('\t') }
            default {
                if ([int]$ch -lt 0x20) {
                    [void]$sb.Append(('\u{0:x4}' -f [int]$ch))
                } else {
                    [void]$sb.Append($ch)
                }
            }
        }
    }
    [void]$sb.Append('"')
    return $sb.ToString()
}

function Get-TextSha256Hex([string]$text) {
    $sha = [System.Security.Cryptography.SHA256]::Create()
    try {
        $bytes = [System.Text.Encoding]::UTF8.GetBytes($text)
        $hash = $sha.ComputeHash($bytes)
        return (-join ($hash | ForEach-Object { $_.ToString('x2') }))
    } finally {
        $sha.Dispose()
    }
}

function Test-Sha256Value([string]$value) {
    return ($value -match '^[0-9a-fA-F]{64}$')
}

function ConvertTo-UrlPath([string]$relativePath) {
    return (($relativePath -split '/') | ForEach-Object { [System.Uri]::EscapeDataString($_) }) -join '/'
}

function Assert-SafeRelativePath([string]$relative) {
    if ([string]::IsNullOrWhiteSpace($relative)) {
        throw 'Пустой путь файла'
    }
    if ($relative.StartsWith('/') -or $relative -match '^[A-Za-z]:') {
        throw "Абсолютный путь запрещён: $relative"
    }
    foreach ($part in $relative.Split('/')) {
        if ($part -eq '' -or $part -eq '.' -or $part -eq '..') {
            throw "Недопустимый сегмент пути: $relative"
        }
        if ($part -notmatch '^[A-Za-z0-9._\- \p{L}()\[\]+@]+$') {
            throw "Недопустимые символы в пути: $relative"
        }
    }
    if ($relative.ToLowerInvariant().EndsWith('.disabled')) {
        throw "Файл .disabled не допускается в server-files: $relative (отключение мода — выбор игрока)"
    }
}

if ($Repo -notmatch '^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$') {
    throw "Некорректный Repo (ожидается owner/name): $Repo"
}
if (-not (Test-Path -LiteralPath $FilesDir -PathType Container)) {
    throw "Папка с серверными файлами не найдена: $FilesDir"
}

if (-not $ValidateOnly) {
    if (-not $LauncherVersion) {
        if (-not (Test-Path -LiteralPath $LauncherReleaseFile -PathType Leaf)) {
            throw "Не найден файл релиза лаунчера: $LauncherReleaseFile. Он должен содержать version, downloadUrl, sha256, size, notes, minVersion."
        }
        try {
            $release = Get-Content -LiteralPath $LauncherReleaseFile -Raw -Encoding UTF8 | ConvertFrom-Json
        } catch {
            throw "Не удалось разобрать $LauncherReleaseFile как JSON: $($_.Exception.Message)"
        }
        if (-not $release) { throw "Файл $LauncherReleaseFile пуст" }
        $LauncherVersion = [string]$release.version
        $LauncherDownloadUrl = [string]$release.downloadUrl
        $LauncherSha256 = [string]$release.sha256
        $LauncherSize = [long]$release.size
        $LauncherNotes = [string]$release.notes
        if ($release.PSObject.Properties.Name -contains 'minVersion') {
            $MinLauncherVersion = [string]$release.minVersion
        }
    }
    if ($LauncherVersion -notmatch '^[0-9A-Za-z][0-9A-Za-z._+-]*$') {
        throw "Некорректная версия лаунчера: $LauncherVersion"
    }
    if ($LauncherDownloadUrl -notmatch '^https://') {
        throw "launcherDownloadUrl должен начинаться с https:// (сейчас: $LauncherDownloadUrl)"
    }
    if (-not (Test-Sha256Value $LauncherSha256)) {
        throw 'launcherSha256 должен состоять из 64 hex-символов'
    }
    $LauncherSha256 = $LauncherSha256.ToLowerInvariant()
    if ($LauncherSize -le 0) {
        throw "launcherSize должен быть больше 0 (сейчас: $LauncherSize)"
    }
    if ($MinLauncherVersion -and $MinLauncherVersion -notmatch '^\d+(\.\d+){1,3}([.\-+][0-9A-Za-z.\-+]+)?$') {
        throw "minVersion должен быть версией вида 1.0.0 (сейчас: $MinLauncherVersion)"
    }
}

if (-not $CommitSha) {
    try {
        $gitOut = & git rev-parse HEAD 2>$null
        if ($LASTEXITCODE -eq 0 -and $gitOut) {
            $CommitSha = ([string]($gitOut | Select-Object -First 1)).Trim()
        }
    } catch {
        $CommitSha = ''
    }
}
if ($CommitSha -notmatch '^[0-9a-fA-F]{40}$') {
    throw 'Не указан корректный CommitSha (40 hex-символов). Запустите скрипт в git-репозитории или передайте -CommitSha явно.'
}
$CommitSha = $CommitSha.ToLowerInvariant()

$filesRoot = (Resolve-Path -LiteralPath $FilesDir).Path.TrimEnd('\', '/')
$relativePaths = New-Object System.Collections.Generic.List[string]
$skippedHidden = 0

foreach ($rootName in $Roots) {
    $lower = $rootName.ToLowerInvariant()
    if ($AllowedRoots -notcontains $lower) {
        throw "Корень «$rootName» не входит в белый список: $($AllowedRoots -join ', ')"
    }
    $rootDir = Join-Path $filesRoot $lower
    if (-not (Test-Path -LiteralPath $rootDir -PathType Container)) {
        continue
    }
    $files = Get-ChildItem -LiteralPath $rootDir -Recurse -File -Force | Sort-Object FullName
    foreach ($file in $files) {
        $rel = $file.FullName.Substring($filesRoot.Length + 1).Replace('\', '/')
        if ($file.Name.StartsWith('.') -or $file.Name -ieq 'Thumbs.db' -or $file.Name -ieq 'desktop.ini') {
            $skippedHidden++
            continue
        }
        Assert-SafeRelativePath $rel
        if (-not $rel.StartsWith($lower + '/')) {
            throw "Файл вне разрешённого корня: $rel"
        }
        if ($file.Length -gt $MaxFileBytes) {
            throw "Файл больше 100 МБ (лимит GitHub): $rel ($($file.Length) байт)"
        }
        $ext = $file.Extension.ToLowerInvariant()
        if ($ext -eq '.jar' -or $ext -eq '.zip') {
            try {
                $zip = [System.IO.Compression.ZipFile]::OpenRead($file.FullName)
                $zip.Dispose()
            } catch {
                throw "Файл $rel не является корректным JAR/ZIP-архивом: $($_.Exception.Message)"
            }
        }
        $relativePaths.Add($rel)
    }
}

$pathArray = $relativePaths.ToArray()
[Array]::Sort($pathArray, [System.StringComparer]::Ordinal)

$entries = New-Object System.Collections.Generic.List[object]
$revisionLines = New-Object System.Collections.Generic.List[string]
foreach ($rel in $pathArray) {
    $full = Join-Path $filesRoot ($rel.Replace('/', '\'))
    $file = Get-Item -LiteralPath $full
    $sha = (Get-FileHash -LiteralPath $full -Algorithm SHA256).Hash.ToLowerInvariant()
    $url = "https://raw.githubusercontent.com/$Repo/$CommitSha/server-files/$(ConvertTo-UrlPath $rel)"
    $entries.Add([pscustomobject]@{
        Path = $rel
        Url = $url
        Sha256 = $sha
        Size = [long]$file.Length
    })
    $revisionLines.Add("$rel`n$sha`n$($file.Length)")
    Write-Host "  + $rel ($($file.Length) байт)"
}

$emptyMarker = 'stone-awakening-server-files-empty'
$revisionText = if ($revisionLines.Count -eq 0) { $emptyMarker } else { $revisionLines -join "`n" }
$revision = (Get-TextSha256Hex $revisionText).Substring(0, 16)

if ($ValidateOnly) {
    Write-Host "Проверка server-files пройдена: файлов $($entries.Count), ревизия $revision, скрытых пропущено $skippedHidden"
    return
}

$generatedAt = (Get-Date).ToUniversalTime().ToString("yyyy-MM-ddTHH:mm:ssZ", $Invariant)
$sb = New-Object System.Text.StringBuilder
[void]$sb.Append("{`n")
[void]$sb.Append("  `"schema`": 2,`n")
[void]$sb.Append('  "generatedAt": ' + (ConvertTo-JsonString $generatedAt) + ",`n")
[void]$sb.Append('  "launcherVersion": ' + (ConvertTo-JsonString $LauncherVersion) + ",`n")
[void]$sb.Append('  "launcherDownloadUrl": ' + (ConvertTo-JsonString $LauncherDownloadUrl) + ",`n")
[void]$sb.Append('  "launcherSha256": ' + (ConvertTo-JsonString $LauncherSha256) + ",`n")
[void]$sb.Append('  "launcherSize": ' + $LauncherSize.ToString($Invariant) + ",`n")
[void]$sb.Append('  "launcherNotes": ' + (ConvertTo-JsonString $LauncherNotes) + ",`n")
if ($MinLauncherVersion) {
    [void]$sb.Append('  "minLauncherVersion": ' + (ConvertTo-JsonString $MinLauncherVersion) + ",`n")
}
[void]$sb.Append('  "filesRevision": ' + (ConvertTo-JsonString $revision) + ",`n")
if ($entries.Count -eq 0) {
    [void]$sb.Append("  `"files`": []`n")
} else {
    [void]$sb.Append("  `"files`": [`n")
    $lines = @()
    foreach ($e in $entries) {
        $lines += '    { "path": ' + (ConvertTo-JsonString $e.Path) +
            ', "url": ' + (ConvertTo-JsonString $e.Url) +
            ', "sha256": ' + (ConvertTo-JsonString $e.Sha256) +
            ', "size": ' + $e.Size.ToString($Invariant) + ' }'
    }
    [void]$sb.Append(($lines -join ",`n") + "`n")
    [void]$sb.Append("  ]`n")
}
[void]$sb.Append("}`n")
$jsonText = $sb.ToString()

$fullOut = [System.IO.Path]::GetFullPath($Output)
$outDir = Split-Path -Parent $fullOut
if ($outDir -and -not (Test-Path -LiteralPath $outDir)) {
    New-Item -ItemType Directory -Force -Path $outDir | Out-Null
}

$unchanged = $false
if (Test-Path -LiteralPath $fullOut -PathType Leaf) {
    try {
        $existingRaw = [System.IO.File]::ReadAllText($fullOut, [System.Text.Encoding]::UTF8)
        $existingObj = $existingRaw | ConvertFrom-Json
        if ($existingObj -and ($existingObj.PSObject.Properties.Name -contains 'generatedAt')) {
            $existingObj.generatedAt = $generatedAt
            $newObj = $jsonText | ConvertFrom-Json
            $cmpExisting = $existingObj | ConvertTo-Json -Depth 10 -Compress
            $cmpNew = $newObj | ConvertTo-Json -Depth 10 -Compress
            if ($cmpExisting -ceq $cmpNew) {
                $unchanged = $true
            }
        }
    } catch {
        $unchanged = $false
    }
}

if ($unchanged) {
    Write-Host "Манифест не изменился: $fullOut (файлов: $($entries.Count), ревизия $revision)"
} else {
    [System.IO.File]::WriteAllText($fullOut, $jsonText, (New-Object System.Text.UTF8Encoding($false)))
    Write-Host "Манифест сохранён: $fullOut (файлов: $($entries.Count), ревизия $revision)"
}
