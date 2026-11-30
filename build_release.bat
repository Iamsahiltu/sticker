@echo off
cd /d "%~dp0"
title Build Sticker Studio Pro Release
set "JAVA_BIN=C:\Program Files\Java\jdk-27.0.1.1\bin"
set "JAVAC=%JAVA_BIN%\javac.exe"
set "JAR=%JAVA_BIN%\jar.exe"
set "JPACKAGE=%JAVA_BIN%\jpackage.exe"

echo [1/4] Cleaning build directories...
if exist "%~dp0java\out" rmdir /s /q "%~dp0java\out"
if exist "%~dp0dist" rmdir /s /q "%~dp0dist"
mkdir "%~dp0java\out"
mkdir "%~dp0dist\input"

echo [2/4] Compiling Java sources...
"%JAVAC%" -d "%~dp0java\out" "%~dp0java\src\sticker\StickerEngine.java" "%~dp0java\src\sticker\LicenseManager.java" "%~dp0java\src\sticker\StickerStudioApp.java"
if %errorlevel% neq 0 exit /b 1

echo [3/4] Creating runnable StickerStudioPro.jar...
"%JAR%" --create --file "%~dp0dist\input\StickerStudioPro.jar" --main-class sticker.StickerStudioApp -C "%~dp0java\out" .
if %errorlevel% neq 0 exit /b 1
copy /y "%~dp0dist\input\StickerStudioPro.jar" "%~dp0dist\StickerStudioPro.jar" > nul

echo [4/4] Packaging standalone Windows app-image (StickerStudioPro.exe)...
"%JPACKAGE%" --type app-image --name StickerStudioPro --app-version 2.0.0 --input "%~dp0dist\input" --main-jar StickerStudioPro.jar --main-class sticker.StickerStudioApp --dest "%~dp0dist"
if %errorlevel% neq 0 exit /b 1

rmdir /s /q "%~dp0dist\input"
echo.
echo [DONE] Release built in dist\:
echo   - dist\StickerStudioPro.jar
echo   - dist\StickerStudioPro\StickerStudioPro.exe
