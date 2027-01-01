# The installer's two pictures, both plain: header with our icon and the name, side with the icon for the first and last page.
# One of each for every scale of the screen: NSIS makes pictures smaller without smoothing, so each is drawn in its own size.
param([string]$folder)
Add-Type -AssemblyName System.Drawing
$icon = [Drawing.Image]::FromFile((Join-Path $PSScriptRoot '..\icon.png'))
$folder = (Resolve-Path $folder).Path

function Draw($name, $width, $height, $what) {
    $picture = New-Object Drawing.Bitmap $width, $height, ([Drawing.Imaging.PixelFormat]::Format24bppRgb)
    $pen = [Drawing.Graphics]::FromImage($picture)
    $pen.InterpolationMode = 'HighQualityBicubic'
    $pen.PixelOffsetMode = 'HighQuality'
    $pen.TextRenderingHint = 'AntiAliasGridFit'
    $pen.Clear([Drawing.ColorTranslator]::FromHtml('#f5f8f8'))
    & $what $pen
    $pen.Dispose()
    $picture.Save((Join-Path $folder $name), [Drawing.Imaging.ImageFormat]::Bmp)
    $picture.Dispose()
}
$ink = New-Object Drawing.SolidBrush ([Drawing.ColorTranslator]::FromHtml('#17212a'))
foreach ($scale in 100, 125, 150, 175, 200, 250, 300) {
    # Whole pixels, or the edges get soft.
    function Size($at100) { [int][math]::Round($at100 * $scale / 100) }
    Draw "header-$scale.bmp" (Size 150) (Size 57) {
        param($pen)
        $pen.DrawImage($icon, (Size 14), (Size 12), (Size 32), (Size 32))
        $font = New-Object Drawing.Font 'Segoe UI Semibold', (Size 17), ([Drawing.GraphicsUnit]::Pixel)
        $middle = New-Object Drawing.StringFormat
        $middle.LineAlignment = 'Center'
        $pen.DrawString('Editotsu', $font, $ink, (New-Object Drawing.RectangleF (Size 50), (Size 12), (Size 100), (Size 32)), $middle)
    }
    Draw "side-$scale.bmp" (Size 164) (Size 314) { param($pen) $pen.DrawImage($icon, (Size 42), (Size 30), (Size 80), (Size 80)) }
}
