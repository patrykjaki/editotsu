# The installer's two pictures, both plain: header.bmp with our icon and the name, side.bmp with the icon for the first and last page.
# Four times as large as needed, for sharp screens.
param([string]$folder)
Add-Type -AssemblyName System.Drawing
$icon = [Drawing.Image]::FromFile((Join-Path $PSScriptRoot '..\icon.png'))

function Draw($name, $width, $height, $what) {
    $picture = New-Object Drawing.Bitmap $width, $height, ([Drawing.Imaging.PixelFormat]::Format24bppRgb)
    $pen = [Drawing.Graphics]::FromImage($picture)
    $pen.SmoothingMode = 'AntiAlias'
    $pen.InterpolationMode = 'HighQualityBicubic'
    $pen.TextRenderingHint = 'AntiAlias'
    $pen.Clear([Drawing.ColorTranslator]::FromHtml('#f5f8f8'))
    & $what $pen
    $pen.Dispose()
    $picture.Save((Join-Path (Resolve-Path $folder) $name), [Drawing.Imaging.ImageFormat]::Bmp)
}
Draw 'header.bmp' 600 228 {
    param($pen)
    $pen.DrawImage($icon, 56, 50, 128, 128)
    $ink = New-Object Drawing.SolidBrush ([Drawing.ColorTranslator]::FromHtml('#17212a'))
    $pen.DrawString('Editotsu', (New-Object Drawing.Font 'Segoe UI Semibold', 68, ([Drawing.GraphicsUnit]::Pixel)), $ink, 204, 66)
}
Draw 'side.bmp' 656 1256 { param($pen) $pen.DrawImage($icon, 168, 120, 320, 320) }
