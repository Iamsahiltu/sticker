@echo off
cd /d "%~dp0"
echo ============================================================
echo  Sticker Studio Pro — Authenticode Signing for Smart App Control
echo ============================================================
echo.
if "%~1"=="" (
    echo Usage: sign_release.bat path\to\CodeSigningCert.pfx [password]
    echo.
    echo To pass Windows 11 Smart App Control without warnings, sign
    echo dist\StickerStudioPro\StickerStudioPro.exe using a trusted
    echo Code Signing certificate ^(DigiCert, Sectigo, GlobalSign, or
    echo Microsoft Azure Trusted Signing^).
    exit /b 1
)

set "PFX=%~1"
set "PASS=%~2"
set "TARGET=%~dp0dist\StickerStudioPro\StickerStudioPro.exe"

if not exist "%TARGET%" (
    echo [ERROR] Build not found: %TARGET%
    echo Run build_release.bat first.
    exit /b 1
)

where signtool.exe >nul 2>&1
if %errorlevel% neq 0 (
    echo [ERROR] signtool.exe not found in PATH. Install Windows SDK Signing Tools.
    exit /b 1
)

if "%PASS%"=="" (
    signtool.exe sign /fd SHA256 /tr http://timestamp.digicert.com /td SHA256 /f "%PFX%" "%TARGET%"
) else (
    signtool.exe sign /fd SHA256 /tr http://timestamp.digicert.com /td SHA256 /f "%PFX%" /p "%PASS%" "%TARGET%"
)
if %errorlevel% neq 0 exit /b 1
signtool.exe verify /pa "%TARGET%"
