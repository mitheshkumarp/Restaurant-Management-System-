@echo off
cd /d "%~dp0"
title Spice Route - keep this window open, close it to stop the app

rem Find the Temurin JDK (user install first, then all-users install) so the old Oracle stub is skipped
for /d %%D in ("%LOCALAPPDATA%\Programs\Eclipse Adoptium\jdk-*") do set "JAVA_HOME=%%D"
for /d %%D in ("%ProgramFiles%\Eclipse Adoptium\jdk-*") do set "JAVA_HOME=%%D"
if defined JAVA_HOME set "PATH=%JAVA_HOME%\bin;%PATH%"

echo Compiling...
javac -cp sqlite-jdbc-3.54.1.0.jar *.java
if errorlevel 1 (
  echo.
  echo Compile failed - see the errors above.
  pause
  exit /b 1
)

echo Starting Spice Route on http://localhost:8080 ...
java --enable-native-access=ALL-UNNAMED -cp ".;sqlite-jdbc-3.54.1.0.jar" WebServer 3 1 8080
echo.
echo The server stopped. If you see an error above, send it to your developer.
pause
