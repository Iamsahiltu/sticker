@echo off
title Sticker Studio Pro
color 0A

set "PYTHON_EXE=C:\Users\Acer\AppData\Local\Programs\Python\Python313\python.exe"
if not exist "%PYTHON_EXE%" (
    set "PYTHON_EXE=python"
)

echo.
echo  =====================================================
echo    ✂  Sticker Studio Pro
echo  =====================================================
echo  Starting application...
echo.

"%PYTHON_EXE%" "%~dp0studio_app.py"
if %errorlevel% neq 0 (
    echo.
    echo  [ERROR] Desktop app failed. Starting Web App fallback...
    start "" http://127.0.0.1:5000
    "%PYTHON_EXE%" "%~dp0run_app.py"
)
