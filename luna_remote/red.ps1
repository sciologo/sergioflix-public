#Requires -RunAsAdministrator
param([switch]$Retirar, [switch]$Hogar)
# Regla separada para Luna, limitada al Python de esta instalacion y su LAN.
$ErrorActionPreference = 'Stop'
Set-Location -LiteralPath (Split-Path -Parent $PSScriptRoot)
$name = 'LunaRemote-HTTPS-LAN'
if ($Retirar) {
    Remove-NetFirewallRule -Name $name
    return
}
$config = Get-Content private/luna/config.json -Raw | ConvertFrom-Json
$ip = Get-NetIPAddress -AddressFamily IPv4 -IPAddress $config.host
$python = & '.\private\luna\venv\Scripts\python.exe' -c 'import sys; print(sys._base_executable)'
if ($LASTEXITCODE -ne 0 -or !$python) { throw 'Falta preparar el entorno de Luna.' }
$profile = (Get-NetConnectionProfile -InterfaceIndex $ip.InterfaceIndex).NetworkCategory
if ($Hogar -and $profile -eq 'Public') {
    Set-NetConnectionProfile -InterfaceIndex $ip.InterfaceIndex -NetworkCategory Private
    $profile = (Get-NetConnectionProfile -InterfaceIndex $ip.InterfaceIndex).NetworkCategory
}
if ($profile -ne 'Private') { throw 'Solo se permite configurar Luna en una red domestica de perfil Privado.' }
if (!(Get-NetFirewallRule -Name $name -ErrorAction SilentlyContinue)) {
    New-NetFirewallRule -Name $name -DisplayName 'Luna Remote HTTPS' -Direction Inbound -Action Allow -Protocol TCP -LocalPort 8743 -RemoteAddress LocalSubnet -LocalAddress $config.host -InterfaceAlias $ip.InterfaceAlias -Program $python -Profile $profile | Out-Null
}
Write-Output 'Regla de Luna Remote preparada.'
