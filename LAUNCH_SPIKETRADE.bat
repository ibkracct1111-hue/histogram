@echo off
echo ===================================
echo   SpikeTrade Professional
echo   Windows Desktop Application
echo   100%% Java - No C++
echo ===================================
echo.
echo Starting SpikeTrade...
echo.

REM Change to the directory where this batch file is located
cd /d "%~dp0"

REM Check if gradlew.bat exists
if exist gradlew.bat (
    echo Using Gradle wrapper...
    call gradlew.bat run
) else if exist gradle\wrapper\gradle-wrapper.jar (
    echo Gradle wrapper found, but gradlew.bat is missing.
    echo Generating gradlew.bat...
    echo You may need to download the Gradle wrapper files.
    echo.
    echo Please run: gradle wrapper
    echo.
    pause
) else (
    echo ERROR: Gradle wrapper not found!
    echo.
    echo To run this application, you need:
    echo   1. Java 19 or higher installed
    echo   2. Gradle installed, OR
    echo   3. The gradle wrapper files (gradlew.bat and gradle folder^)
    echo.
    echo Quick fix:
    echo   1. Install Gradle from https://gradle.org/install/
    echo   2. Run: gradle wrapper
    echo   3. Then run this batch file again
    echo.
    echo Alternative:
    echo   Download the complete project with all files from Replit
    echo.
    pause
    exit /b 1
)

echo.
echo SpikeTrade has exited.
pause
