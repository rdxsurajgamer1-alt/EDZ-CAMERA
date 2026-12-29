@echo off
where gradle >nul 2>nul
if %ERRORLEVEL%==0 (
  gradle %*
) else (
  echo Gradle not found in PATH. Open this project in Android Studio or build via GitHub Actions.
  exit /b 1
)
