param([ValidateSet('enable','disable','stop','restart','check')]$Action)
$ErrorActionPreference='Stop'
Set-Location -LiteralPath $PSScriptRoot
$task=Get-ScheduledTask -TaskName SergioFlix -TaskPath '\' -ErrorAction SilentlyContinue
if ($task -and ($task.Actions.WorkingDirectory -ne $PSScriptRoot -or $task.Actions.Arguments -notmatch 'app\.supervisor')) {
    throw 'Otra instalacion controla la tarea.'
}
$shortcut=Join-Path ([Environment]::GetFolderPath('Startup')) 'SergioFlix.lnk'
if ($Action -eq 'check') {exit 0}
if ($Action -eq 'enable') {
    if ($task) {Enable-ScheduledTask -InputObject $task | Out-Null}
    $link=(New-Object -ComObject WScript.Shell).CreateShortcut($shortcut)
    $link.TargetPath=Join-Path $PSScriptRoot 'SergioFlix.exe'
    $link.WorkingDirectory=$PSScriptRoot
    $link.Arguments='--background'
    $link.Save()
    exit 0
}
if ($Action -eq 'disable') {
    if ($task) {Disable-ScheduledTask -InputObject $task | Out-Null}
    if (Test-Path -LiteralPath $shortcut) {Remove-Item -LiteralPath $shortcut}
    exit 0
}
# Limitar la parada a procesos del entorno propio con el modulo esperado.
if ($task -and $task.State -eq 'Running') {Stop-ScheduledTask -InputObject $task}
$python=Join-Path $PSScriptRoot '.venv\Scripts\python.exe'
foreach ($module in 'app.supervisor','app.manage serve') {
    Get-CimInstance Win32_Process -Filter "Name='python.exe'" | Where-Object {
        $_.ExecutablePath -eq $python -and $_.CommandLine.EndsWith("-m $module")
    } | ForEach-Object {
        & "$env:SystemRoot\System32\taskkill.exe" /PID $_.ProcessId /T /F | Out-Null
    }
}
if (Test-Path private\postgres17\postmaster.pid) {
    & $python -m windows_native stop
    exit $LASTEXITCODE
}
