@echo off
cd /d "%~dp0"
title Sticker Studio Pro (Java Web App)
color 0B

set "JAVA_BIN=C:\Program Files\Java\jdk-27.0.1.1\bin"
if exist "%JAVA_BIN%\javac.exe" (
    set "JAVAC=%JAVA_BIN%\javac.exe"
    set "JAVA=%JAVA_BIN%\java.exe"
) else (
    set "JAVAC=javac"
    set "JAVA=java"
)

if not exist "%~dp0java\out" mkdir "%~dp0java\out"
"%JAVAC%" -d "%~dp0java\out" "%~dp0java\src\sticker\StickerEngine.java" "%~dp0java\src\sticker\StickerWebServer.java"
if %errorlevel% neq 0 (
    echo [ERROR] Java compilation failed.
    pause
    exit /b 1
)

"%JAVA%" -cp "%~dp0java\out" sticker.StickerWebServer
if %errorlevel% neq 0 (
    echo [ERROR] Java Web App exited with error %errorlevel%.
    pause
)
