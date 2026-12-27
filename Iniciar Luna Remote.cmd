@echo off
cd /d "%~dp0"
title Luna Remote
"private\luna\venv\Scripts\python.exe" -m luna_remote servidor
if errorlevel 1 pause
