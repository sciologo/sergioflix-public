@echo off
setlocal
cd /d "%~dp0"
echo Solo para una red domestica de confianza.
echo Si es Publica, cambiara a Privada y se activaran las demas reglas privadas de Windows.
echo Permitira TCP 8743 solo para Python en la interfaz y subred del hogar.
choice /C SN /N /M "Configurar la red de casa para Luna [S/N]? "
if errorlevel 2 exit /b 1
powershell.exe -NoProfile -Command "$ErrorActionPreference='Stop'; $p=Start-Process powershell.exe -PassThru -Verb RunAs -ArgumentList ('-NoProfile -ExecutionPolicy Bypass -File ' + [char]34 + (Resolve-Path 'luna_remote\red.ps1').Path + [char]34 + ' -Hogar') -Wait -WindowStyle Hidden; exit $p.ExitCode"
if errorlevel 1 (
  echo No se pudo configurar la red. Revisa el aviso de administrador.
) else (
  echo Red de Luna configurada.
)
pause
