@echo off
setlocal
cd /d "%~dp0"
set "GRADLE_VERSION=8.6"
set "TOOLS_DIR=%USERPROFILE%\.craft-assistant-tools"
set "GRADLE_HOME=%TOOLS_DIR%\gradle-%GRADLE_VERSION%"
set "GRADLE_ZIP=%TOOLS_DIR%\gradle-%GRADLE_VERSION%-bin.zip"

where javac >nul 2>nul
if errorlevel 1 (
  echo ERROR: JDK not found. Install JDK 17 or newer and add its bin folder to PATH.
  echo Minecraft's bundled Java runtime is not enough; the build needs javac.
  pause
  exit /b 1
)

if not exist "%GRADLE_HOME%\bin\gradle.bat" (
  if not exist "%TOOLS_DIR%" mkdir "%TOOLS_DIR%"
  echo Downloading Gradle %GRADLE_VERSION%...
  powershell -NoProfile -ExecutionPolicy Bypass -Command "$ProgressPreference='SilentlyContinue'; Invoke-WebRequest 'https://services.gradle.org/distributions/gradle-%GRADLE_VERSION%-bin.zip' -OutFile '%GRADLE_ZIP%'"
  if errorlevel 1 (
    echo ERROR: Could not download Gradle. Check your internet connection and try again.
    pause
    exit /b 1
  )
  powershell -NoProfile -ExecutionPolicy Bypass -Command "Expand-Archive -LiteralPath '%GRADLE_ZIP%' -DestinationPath '%TOOLS_DIR%' -Force"
  if errorlevel 1 (
    echo ERROR: Could not unpack Gradle.
    pause
    exit /b 1
  )
)

echo Building Craft Assistant for Minecraft Java 1.20...
call "%GRADLE_HOME%\bin\gradle.bat" --no-daemon --refresh-dependencies clean build
if errorlevel 1 (
  echo.
  echo BUILD FAILED. Copy the full error text if you need help fixing it.
  pause
  exit /b 1
)

echo.
echo BUILD SUCCESSFUL.
echo The installable mod jar should be in build\libs\craft-assistant-mc1.20-0.1.0-alpha.2.jar
pause
