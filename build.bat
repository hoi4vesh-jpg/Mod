@echo off
setlocal
cd /d "%~dp0"
call gradlew.bat --no-daemon clean build
if errorlevel 1 exit /b 1
echo Installable JAR: build\libs\craft-assistant-mc1.20-*.jar (not -sources.jar)
