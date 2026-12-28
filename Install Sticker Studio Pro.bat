@echo off
title Install Sticker Studio Pro v2.0
cd /d "%~dp0"

set "INSTALL_DIR=%LOCALAPPDATA%\StickerStudioPro"
set "JAVA_EXE=C:\Program Files\Java\jdk-27.0.1.1\bin\javaw.exe"
if not exist "%JAVA_EXE%" set "JAVA_EXE=javaw.exe"

echo ============================================================
echo   Sticker Studio Pro v2.0 — Local Installer
echo ============================================================
echo.

if not exist "%~dp0dist\StickerStudioPro.jar" (
    echo [ERROR] dist\StickerStudioPro.jar not found.
    echo Run build_release.bat first.
    pause
    exit /b 1
)

echo [1/3] Copying application files to %INSTALL_DIR%...
if not exist "%INSTALL_DIR%\static" mkdir "%INSTALL_DIR%\static"
copy /y "%~dp0dist\StickerStudioPro.jar" "%INSTALL_DIR%\StickerStudioPro.jar" > nul
if exist "%~dp0dist\StickerStudioPro.jar.sha256" copy /y "%~dp0dist\StickerStudioPro.jar.sha256" "%INSTALL_DIR%\StickerStudioPro.jar.sha256" > nul
if exist "%~dp0static\app_icon.png" copy /y "%~dp0static\app_icon.png" "%INSTALL_DIR%\static\app_icon.png" > nul
if exist "%~dp0static\app_icon.ico" copy /y "%~dp0static\app_icon.ico" "%INSTALL_DIR%\static\app_icon.ico" > nul

echo [2/3] Creating launcher script...
(
    echo @echo off
    echo cd /d "%INSTALL_DIR%"
    echo start "" "%JAVA_EXE%" -jar "%INSTALL_DIR%\StickerStudioPro.jar"
) > "%INSTALL_DIR%\Run Sticker Studio Pro.bat"

echo [3/3] Creating Desktop shortcut...
powershell -NoProfile -Command "$ws = New-Object -ComObject WScript.Shell; $sc = $ws.CreateShortcut([Environment]::GetFolderPath('Desktop') + '\Sticker Studio Pro.lnk'); $sc.TargetPath = '%JAVA_EXE%'; $sc.Arguments = '-jar \"' + '%INSTALL_DIR%\StickerStudioPro.jar' + '\"'; $sc.WorkingDirectory = '%INSTALL_DIR%'; if (Test-Path '%INSTALL_DIR%\static\app_icon.ico') { $sc.IconLocation = '%INSTALL_DIR%\static\app_icon.ico' }; $sc.Description = 'Sticker Studio Pro v2.0 - Die-Cut Contour & Plotter Sheet Generator'; $sc.Save()"

echo.
echo [DONE] Sticker Studio Pro v2.0 installed to:
echo   %INSTALL_DIR%
echo.
echo A shortcut named "Sticker Studio Pro" has been added to your Desktop.
echo.
set /p RUNNOW="Launch Sticker Studio Pro now? (Y/N): "
if /i "%RUNNOW%"=="Y" start "" "%JAVA_EXE%" -jar "%INSTALL_DIR%\StickerStudioPro.jar"
