@echo off
cd /d "%~dp0"
set "JAVA_BIN=C:\Program Files\Java\jdk-27.0.1.1\bin"
if exist "%JAVA_BIN%\javac.exe" (
    set "JAVAC=%JAVA_BIN%\javac.exe"
    set "JAVAW=%JAVA_BIN%\javaw.exe"
) else (
    set "JAVAC=javac"
    set "JAVAW=javaw"
)

if not exist "%~dp0java\out" mkdir "%~dp0java\out"

set "NEED_BUILD=0"
if /i "%~1"=="--rebuild" set "NEED_BUILD=1"
if not exist "%~dp0java\out\sticker\StickerStudioApp.class" set "NEED_BUILD=1"
if "%NEED_BUILD%"=="0" (
    powershell -NoProfile -Command "$outTime = (Get-Item 'java\out\sticker\StickerStudioApp.class').LastWriteTimeUtc; $newer = Get-ChildItem 'java\src\sticker\*.java' | Where-Object { $_.LastWriteTimeUtc -gt $outTime }; if ($newer) { exit 1 } else { exit 0 }"
    if errorlevel 1 set "NEED_BUILD=1"
)

if "%NEED_BUILD%"=="1" (
    echo Compiling Sticker Studio Pro...
    "%JAVAC%" --release 21 -encoding UTF-8 -d "%~dp0java\out" "%~dp0java\src\sticker\SecurityGuard.java" "%~dp0java\src\sticker\StickerEngine.java" "%~dp0java\src\sticker\PreflightChecker.java" "%~dp0java\src\sticker\SheetPreset.java" "%~dp0java\src\sticker\SheetExporter.java" "%~dp0java\src\sticker\AutoUpdater.java" "%~dp0java\src\sticker\LicenseManager.java" "%~dp0java\src\sticker\StudioTheme.java" "%~dp0java\src\sticker\StudioImagePicker.java" "%~dp0java\src\sticker\QrGenerator.java" "%~dp0java\src\sticker\QrImageShare.java" "%~dp0java\src\sticker\WebImageImporter.java" "%~dp0java\src\sticker\StudioExtras.java" "%~dp0java\src\sticker\StickerStudioApp.java"
    if %errorlevel% neq 0 (
        echo [ERROR] Java compilation failed.
        pause
        exit /b 1
    )
)

start "" "%JAVAW%" -Dsun.java2d.d3d=false -Dsun.java2d.noddraw=true -Xms64m -Xmx768m -cp "%~dp0java\out" sticker.StickerStudioApp
