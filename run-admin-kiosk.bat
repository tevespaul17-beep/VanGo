@echo off
setlocal
cd /d "%~dp0"

if not exist "out" mkdir "out"

echo Compiling VanGo Admin and Driver Portal source files...
javac --module-path "javafx-sdk-27.0.1\lib" --add-modules javafx.controls,javafx.swing,javafx.web -cp ".;lib\*" -d "out" *.java
if errorlevel 1 (
    echo.
    echo Compilation failed. Please check the errors above.
    pause
    exit /b 1
)

if exist "map2.html" (
    copy /y "map2.html" "out\map2.html" >nul
)

if exist "map_tiles" (
    xcopy /e /i /y "map_tiles" "out\map_tiles" >nul
)

if exist "leaflet" (
    xcopy /e /i /y "leaflet" "out\leaflet" >nul
)

if exist "images" (
    xcopy /e /i /y "images" "out\images" >nul
)

if exist "VanGo logo.png" (
    copy /y "VanGo logo.png" "out\VanGo logo.png" >nul
)

echo Launching VanGo Admin and Driver Portal...
java --module-path "javafx-sdk-27.0.1\lib" --add-modules javafx.controls,javafx.swing,javafx.web -cp "out;lib\*" AdminKioskApp
if errorlevel 1 (
    echo.
    echo Admin Kiosk exited with an error.
    pause
    exit /b 1
)

endlocal