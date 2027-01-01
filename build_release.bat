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

echo [2/4] Compiling Java sources (JDK 21+ compatible)...
"%JAVAC%" --release 21 -encoding UTF-8 -d "%~dp0java\out" "%~dp0java\src\sticker\SecurityGuard.java" "%~dp0java\src\sticker\StickerEngine.java" "%~dp0java\src\sticker\PreflightChecker.java" "%~dp0java\src\sticker\SheetPreset.java" "%~dp0java\src\sticker\SheetExporter.java" "%~dp0java\src\sticker\AutoUpdater.java" "%~dp0java\src\sticker\LicenseManager.java" "%~dp0java\src\sticker\StudioTheme.java" "%~dp0java\src\sticker\StudioImagePicker.java" "%~dp0java\src\sticker\QrGenerator.java" "%~dp0java\src\sticker\QrImageShare.java" "%~dp0java\src\sticker\WebImageImporter.java" "%~dp0java\src\sticker\StudioExtras.java" "%~dp0java\src\sticker\StickerStudioApp.java"
if %errorlevel% neq 0 exit /b 1

echo [3/4] Creating runnable StickerStudioPro.jar + SHA-256 checksum...
(
echo Implementation-Title: Sticker Studio Pro
echo Implementation-Version: 2.8.0
) > "%~dp0dist\manifest.mf"
"%JAR%" --create --file "%~dp0dist\input\StickerStudioPro.jar" --manifest "%~dp0dist\manifest.mf" --main-class sticker.StickerStudioApp -C "%~dp0java\out" .
if %errorlevel% neq 0 exit /b 1
copy /y "%~dp0dist\input\StickerStudioPro.jar" "%~dp0dist\StickerStudioPro.jar" > nul
powershell -NoProfile -Command "(Get-FileHash -Algorithm SHA256 '%~dp0dist\StickerStudioPro.jar').Hash" > "%~dp0dist\StickerStudioPro.jar.sha256"

echo [4/4] Packaging standalone Windows app-image (StickerStudioPro.exe)...
"%JPACKAGE%" --type app-image --name StickerStudioPro --app-version 2.8.0 --vendor "Sticker Studio Pro" --description "Sticker Studio Pro - Die-Cut Contour and Plotter Sheet Engine" --copyright "Copyright (c) 2027 Sticker Studio Pro" --icon "%~dp0static\app_icon.ico" --input "%~dp0dist\input" --main-jar StickerStudioPro.jar --main-class sticker.StickerStudioApp --java-options "-Dsun.java2d.d3d=false" --java-options "-Dsun.java2d.noddraw=true" --java-options "-Xms64m" --java-options "-Xmx768m" --dest "%~dp0dist"
if %errorlevel% neq 0 exit /b 1
if not exist "%~dp0dist\StickerStudioPro\static" mkdir "%~dp0dist\StickerStudioPro\static"
copy /y "%~dp0static\app_icon.png" "%~dp0dist\StickerStudioPro\static\app_icon.png" > nul

rmdir /s /q "%~dp0dist\input"
echo.
echo [DONE] Release built in dist\:
echo   - dist\StickerStudioPro.jar
echo   - dist\StickerStudioPro\StickerStudioPro.exe
