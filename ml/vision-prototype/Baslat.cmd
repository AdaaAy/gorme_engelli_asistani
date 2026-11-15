@echo off
cd /d "%~dp0"
if not exist ".venv\Scripts\python.exe" (
    echo Projenin Python ortami bulunamadi. README dosyasindaki kurulumu uygulayin.
    pause
    exit /b 1
)
".venv\Scripts\python.exe" "scripts\desktop_app.py"
if errorlevel 1 pause
