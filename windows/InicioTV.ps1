# Ejecutar en la carpeta local de la copia, junto a tv.json y tv_start.py.
param([Parameter(Mandatory)][ValidateSet('Activar','Desactivar')]$Accion)
$ErrorActionPreference = 'Stop'
$startup = [Environment]::GetFolderPath('Startup')
$linkPath = Join-Path $startup 'Inicio TV SergioFlix.lnk'
$script = Join-Path $PSScriptRoot 'tv_start.py'
$pauseFile = Join-Path $PSScriptRoot 'pausa'
$link = (New-Object -ComObject WScript.Shell).CreateShortcut($linkPath)
if ((Test-Path -LiteralPath $linkPath) -and $link.Arguments -ne ('"' + $script + '"')) {
    throw 'Hay otro acceso de inicio con el mismo nombre.'
}
if ($Accion -eq 'Desactivar') {
    Set-Content -LiteralPath $pauseFile -Value 'Pausa'
    if (Test-Path -LiteralPath $linkPath) { Remove-Item -LiteralPath $linkPath }
    Write-Output 'Inicio de TV desactivado.'
    exit 0
}
$config = Get-Content -LiteralPath (Join-Path $PSScriptRoot 'tv.json') -Raw | ConvertFrom-Json
$python = Join-Path $config.python 'pythonw.exe'
if (!(Test-Path -LiteralPath $python) -or !(Test-Path -LiteralPath $script)) {
    throw 'Falta Python o tv_start.py.'
}
$link.TargetPath = $python
$link.WorkingDirectory = $PSScriptRoot
$link.Arguments = '"' + $script + '"'
$link.Save()
if (Test-Path -LiteralPath $pauseFile) { Remove-Item -LiteralPath $pauseFile }
Start-Process -FilePath $python -ArgumentList $link.Arguments -WorkingDirectory $PSScriptRoot -WindowStyle Hidden
Write-Output 'Inicio de TV activado para este usuario.'
