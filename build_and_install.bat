@echo off
echo ==========================================
echo Auto-Rotate Fix App - Build & Install
echo ==========================================
echo.

REM Check if ADB is available
where adb >nul 2>nul
if %errorlevel% neq 0 (
    echo ADB not found in PATH.
    echo Trying common locations...
    set ADB_PATH=C:\Users\%USERNAME%\AppData\Local\Android\Sdk\platform-tools\adb.exe
    if not exist "%ADB_PATH%" (
        echo ERROR: ADB not found at %ADB_PATH%
        echo Please install Android SDK Platform Tools or add to PATH
        pause
        exit /b 1
    )
    echo Found ADB at %ADB_PATH%
) else (
    set ADB_PATH=adb
)

echo.
echo Checking connected devices...
%ADB_PATH% devices

echo.
echo Building APK...
call gradlew.bat assembleDebug

if %errorlevel% neq 0 (
    echo.
    echo BUILD FAILED!
    echo Try opening in Android Studio instead.
    pause
    exit /b 1
)

echo.
echo Build successful! Installing...
%ADB_PATH% install -r app\build\outputs\apk\debug\app-debug.apk

if %errorlevel% neq 0 (
    echo.
    echo INSTALL FAILED!
    echo Try uninstalling old version first: %ADB_PATH% uninstall com.example.autorotateapp
    pause
    exit /b 1
)

echo.
echo ==========================================
echo INSTALL COMPLETE!
echo ==========================================
echo.
echo Next steps on your device:
echo 1. Open "Auto-Rotate Fix" app
echo 2. Grant "Body Sensors" permission when prompted
echo 3. Click "Grant Permission" button for Modify System Settings
echo 4. Disable battery optimization for the app
echo 5. Click "START Auto-Rotate"
echo.
pause