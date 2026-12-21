$ErrorActionPreference='Stop'
Set-Location (Split-Path $PSScriptRoot)
New-Item -ItemType Directory dist -Force | Out-Null
# Generar el ICO del recurso de marca existente.
Add-Type -AssemblyName System.Drawing
$src=[Drawing.Image]::FromFile((Resolve-Path tizen/app/icon.png))
$out=[IO.BinaryWriter]::new([IO.File]::Create("$PWD\dist\SergioFlix.ico"))
$out.Write([byte[]](0,0,1,0,6,0))
$offset=102
$images=foreach($size in 16,24,32,48,64,256) {
    $bitmap=[Drawing.Bitmap]::new($src,$size,$size)
    $stream=[IO.MemoryStream]::new()
    $bitmap.Save($stream,[Drawing.Imaging.ImageFormat]::Png)
    $n=$size%256
    $out.Write([byte[]]($n,$n,0,0,1,0,32,0))
    $out.Write([int]$stream.Length)
    $out.Write([int]$offset)
    $offset+=$stream.Length
    $bitmap.Dispose()
    $stream
}
foreach($stream in $images){$out.Write($stream.ToArray());$stream.Dispose()}
$out.Close()
$src.Dispose()
& "$env:WINDIR\Microsoft.NET\Framework64\v4.0.30319\csc.exe" /nologo /target:winexe /codepage:65001 /win32icon:dist\SergioFlix.ico /out:dist\SergioFlix.exe windows\Tray.cs
if ($LASTEXITCODE) {throw 'Error compilando la bandeja'}
& "$env:LOCALAPPDATA\Programs\Inno Setup 6\ISCC.exe" /Qp windows\Setup.iss
if ($LASTEXITCODE) {throw 'Error creando el instalador'}
