@echo off
cd /d "%~dp0"
".venv\Scripts\python.exe" "scripts\android_device.py" install
pause
