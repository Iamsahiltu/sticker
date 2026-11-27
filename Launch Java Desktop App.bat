@echo off
cd /d "%~dp0"
title Sticker Studio Pro (Java Desktop)
color 0A

set "JAVA_BIN=C:\Program Files\Java\jdk-27.0.1.1\bin"
if exist "%JAVA_BIN%\javac.exe" (
    set "JAVAC=%JAVA_BIN%\javac.exe"
    set "JAVA=%JAVA_BIN%\java.exe"
) else (
    set "JAVAC=javac"
    set "JAVA=java"
)

if not exist "%~dp0java\out" mkdir "%~dp0java\out"
"%JAVAC%" -d "%~dp0java\out" "%~dp0java\src\sticker\StickerEngine.java" "%~dp0java\src\sticker\StickerStudioApp.java"
if %errorlevel% neq 0 (
    echo [ERROR] Java compilation failed.
    pause
    exit /b 1
)

"%JAVA%" -cp "%~dp0java\out" sticker.StickerStudioApp
if %errorlevel% neq 0 (
    echo [ERROR] Java Desktop App exited with error %errorlevel%.
    pause
)
