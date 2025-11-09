@echo off
setlocal enabledelayedexpansion

set "TARGET_FILE=SpikeTradeApp.java"
set "TEMP_FILE=%TARGET_FILE%.tmp"
set "FIND_LINE=    grpcClient.streamQuotes(symbol, "
set "INSERT_LINE_1=    // FIX: Reordered startup for immediate signal detection (Problem #11 Fixed)"
set "INSERT_LINE_2=    grpcClient.startTrading(symbol);"

echo --------------------------------------------------------
echo SpikeTradeApp Startup Order Fix (Problem #11)
echo --------------------------------------------------------

if not exist "%TARGET_FILE%" (
echo. ERROR: The file %TARGET_FILE% was not found in the current directory.
echo. Please ensure the Java file is next to this script.
goto :end
)

echo. Backing up original file to %TARGET_FILE%.bak
copy "%TARGET_FILE%" "%TARGET_FILE%.bak" >nul

echo. Applying patch... (Searching for streaming calls inside addTicker())

set "PATCHED=0"
(
for /f "delims=" %%l in ('type "%TARGET_FILE%"') do (
set "LINE=%%l"

    :: Check if the line matches the one *before* which we need to insert the fix
    echo !LINE! | findstr /R /C:"%FIND_LINE%" >nul
    if not errorlevel 1 (
        if "!PATCHED!"=="0" (
            echo. Found target line. Inserting startTrading() call...
            
            :: Insert the fix lines
            echo %INSERT_LINE_1%
            echo %INSERT_LINE_2%
            
            set "PATCHED=1"
        )
    )
    
    :: Write the original line (including the matched line)
    echo !LINE!
)


) > "%TEMP_FILE%"

if "!PATCHED!"=="1" (
echo.
echo. Patch applied successfully!
move /y "%TEMP_FILE%" "%TARGET_FILE%" >nul
) else (
echo.
echo. WARNING: Target line not found. The file may already be patched or modified.
del "%TEMP_FILE%"
)

:end
echo.
echo --------------------------------------------------------
endlocal
pause