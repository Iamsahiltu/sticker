@echo off
title Sticker Studio Pro — Desktop App
color 0A

set "PYTHON_EXE=C:\Users\Acer\AppData\Local\Programs\Python\Python313\python.exe"
if not exist "%PYTHON_EXE%" (
    set "PYTHON_EXE=python"
)

echo.
echo  =====================================================
echo    ✂  Sticker Studio Pro — Desktop App
echo  =====================================================
echo.

"%PYTHON_EXE%" "%~dp0studio_app.py"
if %errorlevel% neq 0 (
    echo.
    echo  [ERROR] Desktop App failed to start.
    echo  Press any key to keep window open...
    pause
)
