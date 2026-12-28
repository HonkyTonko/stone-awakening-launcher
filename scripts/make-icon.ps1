# Генерирует installer\StoneAwakening.ico из src\main\resources\assets\ui\logo.png.
# Используется jpackage (--icon) и Inno Setup (SetupIconFile / UninstallDisplayIcon).
# Требуется Windows PowerShell 5.1+ (System.Drawing) или PowerShell 7 с System.Drawing.Common.

$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Drawing

$root = Split-Path -Parent $PSScriptRoot
$logoPath = Join-Path $root 'src\main\resources\assets\ui\logo.png'
$outPath = Join-Path $root 'installer\StoneAwakening.ico'
New-Item -ItemType Directory -Force -Path (Split-Path -Parent $outPath) | Out-Null

function New-RoundedRectPath([System.Drawing.RectangleF]$rect, [float]$radius) {
    $path = New-Object System.Drawing.Drawing2D.GraphicsPath
    $d = $radius * 2
    $path.AddArc($rect.X, $rect.Y, $d, $d, 180, 90)
    $path.AddArc($rect.Right - $d, $rect.Y, $d, $d, 270, 90)
    $path.AddArc($rect.Right - $d, $rect.Bottom - $d, $d, $d, 0, 90)
    $path.AddArc($rect.X, $rect.Bottom - $d, $d, $d, 90, 90)
    $path.CloseFigure()
    return $path
}

# 1. Рисуем мастер-иконку 256x256: кремовый скруглённый квадрат с зелёной рамкой и логотипом.
$size = 256
$bmp = New-Object System.Drawing.Bitmap($size, $size, [System.Drawing.Imaging.PixelFormat]::Format32bppArgb)
$g = [System.Drawing.Graphics]::FromImage($bmp)
$g.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::AntiAlias
$g.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
$g.PixelOffsetMode = [System.Drawing.Drawing2D.PixelOffsetMode]::HighQuality
$g.Clear([System.Drawing.Color]::Transparent)

$outer = New-Object System.Drawing.RectangleF(6, 6, 244, 244)
$outerPath = New-RoundedRectPath $outer 54
$bgBrush = New-Object System.Drawing.Drawing2D.LinearGradientBrush($outer, [System.Drawing.Color]::FromArgb(255, 255, 250, 240), [System.Drawing.Color]::FromArgb(255, 230, 244, 214), 60)
$g.FillPath($bgBrush, $outerPath)
$borderPen = New-Object System.Drawing.Pen([System.Drawing.Color]::FromArgb(255, 27, 128, 32), 12)
$g.DrawPath($borderPen, $outerPath)

# Логотип 48x44 увеличиваем ровно в 3.5 раза (пиксельный стиль -> NearestNeighbor).
$logo = [System.Drawing.Image]::FromFile($logoPath)
$drawW = 192
$drawH = [int]([math]::Round($logo.Height * ($drawW / $logo.Width)))
$drawX = [int](($size - $drawW) / 2)
$drawY = [int](($size - $drawH) / 2)
$g.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::NearestNeighbor
$g.PixelOffsetMode = [System.Drawing.Drawing2D.PixelOffsetMode]::Half
$g.DrawImage($logo, $drawX, $drawY, $drawW, $drawH)
$logo.Dispose()
$g.Dispose()
$bgBrush.Dispose()
$borderPen.Dispose()
$outerPath.Dispose()

# 2. Сохраняем PNG-кадры разных размеров (PNG внутри ICO поддерживается Windows Vista+).
$sizes = @(256, 128, 64, 48, 32, 16)
$frames = @()
foreach ($s in $sizes) {
    $frame = New-Object System.Drawing.Bitmap($s, $s, [System.Drawing.Imaging.PixelFormat]::Format32bppArgb)
    $fg = [System.Drawing.Graphics]::FromImage($frame)
    $fg.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::AntiAlias
    $fg.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
    $fg.PixelOffsetMode = [System.Drawing.Drawing2D.PixelOffsetMode]::HighQuality
    $fg.Clear([System.Drawing.Color]::Transparent)
    $fg.DrawImage($bmp, 0, 0, $s, $s)
    $fg.Dispose()
    $ms = New-Object System.IO.MemoryStream
    $frame.Save($ms, [System.Drawing.Imaging.ImageFormat]::Png)
    $frames += , @($s, $ms.ToArray())
    $frame.Dispose()
    $ms.Dispose()
}
$bmp.Dispose()

# 3. Собираем ICO-файл вручную: ICONDIR + ICONDIRENTRY[] + PNG-данные.
$fs = [System.IO.File]::Create($outPath)
$bw = New-Object System.IO.BinaryWriter($fs)
$bw.Write([UInt16]0)
$bw.Write([UInt16]1)
$bw.Write([UInt16]$frames.Count)
$offset = 6 + 16 * $frames.Count
foreach ($f in $frames) {
    $dim = [int]$f[0]
    $data = [byte[]]$f[1]
    $dimByte = if ($dim -ge 256) { 0 } else { $dim }
    $bw.Write([byte]$dimByte)
    $bw.Write([byte]$dimByte)
    $bw.Write([byte]0)
    $bw.Write([byte]0)
    $bw.Write([UInt16]1)
    $bw.Write([UInt16]32)
    $bw.Write([UInt32]$data.Length)
    $bw.Write([UInt32]$offset)
    $offset += $data.Length
}
foreach ($f in $frames) {
    $bw.Write([byte[]]$f[1])
}
$bw.Flush()
$bw.Close()
$fs.Close()

Write-Output "Иконка сохранена: $outPath ($((Get-Item $outPath).Length) байт)"
