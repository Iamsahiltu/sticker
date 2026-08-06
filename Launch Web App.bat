@echo off
title Sticker Studio Pro — Web App
color 0B

set "PYTHON_EXE=C:\Users\Acer\AppData\Local\Programs\Python\Python313\python.exe"
if not exist "%PYTHON_EXE%" (
    set "PYTHON_EXE=python"
)

echo.
echo  =====================================================
echo    ✂  Sticker Studio Pro — Web App
echo  =====================================================
echo  Opening browser at http://127.0.0.1:5000 ...
echo.

start "" http://127.0.0.1:5000
"%PYTHON_EXE%" "%~dp0run_app.py"
if %errorlevel% neq 0 (
    echo.
    echo  [ERROR] Web App failed to start.
    pause
)
