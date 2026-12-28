@echo off
setlocal
cd /d "%~dp0"

rem 需要 JDK 17；请提前设置 JAVA_HOME，或让 java 在 PATH 中可用。
rem Android SDK 位置通过 ANDROID_HOME 环境变量，或项目根目录的 local.properties（sdk.dir=...）指定。

call gradlew.bat assembleDebug --console=plain
if errorlevel 1 (
    echo.
    echo [FAILED] Build error, see log above.
    exit /b 1
)

if not exist "dist" mkdir "dist"
copy /y "app\build\outputs\apk\debug\app-debug.apk" "dist\KaoQin-debug.apk" >nul
echo.
echo [OK] APK: %~dp0dist\KaoQin-debug.apk
endlocal