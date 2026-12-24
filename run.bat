@echo off
rem Starts scrcpy GUI from this folder through the Maven Wrapper (Windows).
rem Needs JDK 21 or newer. Without one, java-setup.ps1 asks for its folder. Never installs anything or asks for admin rights.
setlocal

rem Work from this script's own folder, wherever it is started from (%~dp0 keeps spaces in paths intact).
cd /d "%~dp0"

set "ASKED="
:findjava
rem Find javac the way the Maven Wrapper finds Java: JAVA_HOME first, then PATH.
rem javac, not java: a JRE alone can't compile the app. One-line ifs, so a "(x86)" in a path can't break them.
set "JAVAC="
if defined JAVA_HOME set "JAVAC=%JAVA_HOME%\bin\javac.exe"
if not defined JAVA_HOME for /f "delims=" %%j in ('where javac 2^>nul') do if not defined JAVAC set "JAVAC=%%j"
if not defined JAVAC goto nojava
if not exist "%JAVAC%" goto nojava

rem "javac 21.0.5" gives 21; the old style "javac 1.8.0_402" gives 1, which is too old as well.
rem "call" first, so cmd keeps the quotes around a path with spaces.
set "FOUND="
for /f "tokens=2" %%v in ('call "%JAVAC%" -version 2^>^&1') do if not defined FOUND set "FOUND=%%v"
set "MAJOR="
for /f "delims=." %%m in ("%FOUND%") do set "MAJOR=%%m"
if not defined MAJOR goto oldjava
if %MAJOR% LSS 21 goto oldjava

title scrcpy GUI
echo.
echo   scrcpy GUI is starting. Please wait and don't start it again: the app window opens by itself.
echo   Keep this window open while you use the app. Closing it can close the app too.
echo.
if not exist "target\classes\" echo First start: downloading Maven and the app's libraries. This needs internet and can take a few minutes.

rem Launcher.java runs the Maven Wrapper and draws the progress. The bars need UTF-8; the old code page comes back after.
set "OLDCP="
for /f "tokens=2 delims=:." %%c in ('chcp') do set "OLDCP=%%c"
chcp 65001 >nul
call "%JAVAC:javac.exe=java.exe%" launcher\Launcher.java
set "CODE=%ERRORLEVEL%"
if defined OLDCP chcp %OLDCP% >nul
if "%CODE%"=="0" exit /b 0
pause
exit /b %CODE%

:nojava
set "WHY=No Java compiler (javac) was found on this PC."
if defined JAVA_HOME set "WHY=JAVA_HOME does not point to a JDK."
goto askjava

:oldjava
set "WHY=Found Java %FOUND%, which is too old."

:askjava
echo %WHY% JDK 21 or newer is needed.
if defined ASKED goto help
set "ASKED=1"
echo Please answer in the setup window...
set "JDK="
for /f "delims=" %%j in ('powershell -NoProfile -ExecutionPolicy Bypass -File launcher\java-setup.ps1 "%WHY%"') do set "JDK=%%j"
if not defined JDK goto help
set "JAVA_HOME=%JDK%"
goto findjava

:help
echo Install JDK 21 or newer, then open a new terminal and run this again. See README.md for details.
echo   Eclipse Temurin 21 .msi from https://adoptium.net - tick "Set JAVA_HOME" and "Add to PATH"
echo   or in a terminal: winget install EclipseAdoptium.Temurin.21.JDK
pause
exit /b 1
