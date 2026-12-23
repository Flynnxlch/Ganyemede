@echo off
rem Starts scrcpy GUI from this folder through the Maven Wrapper (Windows).
rem Needs JDK 21 or newer. It installs nothing and never asks for admin rights: it only checks and prints instructions.
setlocal

rem Work from this script's own folder, wherever it is started from (%~dp0 keeps spaces in paths intact).
cd /d "%~dp0"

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

if not exist "target\classes\" echo First start: downloading Maven and the app's libraries. This needs internet and can take a few minutes.

rem The full path, because Windows can be set not to run programs from the current folder.
call "%~dp0mvnw.cmd" -q javafx:run
set "CODE=%ERRORLEVEL%"
if "%CODE%"=="0" exit /b 0
echo.
echo The app stopped with an error, exit code %CODE%. See the messages above.
pause
exit /b %CODE%

:nojava
if defined JAVA_HOME echo No javac.exe in JAVA_HOME "%JAVA_HOME%". It must point to a JDK 21 or newer.
if not defined JAVA_HOME echo No Java compiler, javac, found on PATH.
goto help

:oldjava
echo Found javac %FOUND% at "%JAVAC%", but JDK 21 or newer is needed.

:help
echo Install JDK 21 or newer, then open a new terminal and run this again. See README.md for details.
echo   Eclipse Temurin 21 .msi from https://adoptium.net - tick "Set JAVA_HOME" and "Add to PATH"
echo   or in a terminal: winget install EclipseAdoptium.Temurin.21.JDK
pause
exit /b 1
