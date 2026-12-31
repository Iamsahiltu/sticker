@echo off
cd /d "%~dp0"
set "JAVA_BIN=C:\Program Files\Java\jdk-27.0.1.1\bin"
if exist "%JAVA_BIN%\javac.exe" (
    set "JAVAC=%JAVA_BIN%\javac.exe"
    set "JAVA=%JAVA_BIN%\java.exe"
) else (
    set "JAVAC=javac"
    set "JAVA=java"
)

if not exist "%~dp0java\out" mkdir "%~dp0java\out"
if not exist "%~dp0tools\keygen\out" mkdir "%~dp0tools\keygen\out"

"%JAVAC%" -encoding UTF-8 -d "%~dp0java\out" "%~dp0java\src\sticker\SecurityGuard.java" "%~dp0java\src\sticker\LicenseManager.java"
if %errorlevel% neq 0 pause & exit /b 1

"%JAVAC%" -encoding UTF-8 -cp "%~dp0java\out" -d "%~dp0tools\keygen\out" "%~dp0tools\keygen\KeyGen.java"
if %errorlevel% neq 0 pause & exit /b 1

set /p CUST="Enter Customer Name / Code (e.g. JOHNDOE): "
set /p MID="Enter Customer Machine ID (8 hex chars, leave blank for THIS PC): "
"%JAVA%" -cp "%~dp0tools\keygen\out;%~dp0java\out" KeyGen "%CUST%" "%MID%"
pause
