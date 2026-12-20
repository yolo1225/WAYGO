@echo off
setlocal
cd /d "%~dp0" || exit /b 1

set "BACKEND_ACTION=backend"
if /i "%~1"=="issue1" set "BACKEND_ACTION=backend-issue1"
if not "%~1"=="" if /i not "%~1"=="issue1" (
    echo Usage: start.bat [issue1]
    exit /b 1
)

pwsh -NoLogo -Command "if (-not (Get-Command mvn -ErrorAction SilentlyContinue)) { throw 'Maven is unavailable.' }; $dockerOS = docker info --format '{{.OSType}}' 2>$null; if ($LASTEXITCODE -ne 0 -or $dockerOS -ne 'linux') { exit 1 }"
if errorlevel 1 (
    echo Check PowerShell 7, Maven, and Docker Desktop in Linux container mode.
    goto :failed
)

pwsh -NoLogo -Command "if (!(Get-Command node -ErrorAction SilentlyContinue) -or !(node --version 2>$null)) { $env:Path = 'D:\develop\nvm\v22.22.0;' + $env:Path }; if (!(node --version)) { exit 1 }; if (!(Test-Path 'frontend/node_modules/.bin/vite.cmd')) { npm.cmd ci --prefix frontend; if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE } }"
if errorlevel 1 goto :failed

start "WAYGO Backend" pwsh -NoLogo -NoExit -ExecutionPolicy Bypass -Command "& './dev.ps1' %BACKEND_ACTION%"
if errorlevel 1 goto :failed

echo Frontend: http://localhost:5173
echo Mailpit:  http://localhost:8026
echo Wait for Spring Boot startup in the WAYGO Backend window before signing in.
pwsh -NoLogo -Command "if (!(Get-Command node -ErrorAction SilentlyContinue) -or !(node --version 2>$null)) { $env:Path = 'D:\develop\nvm\v22.22.0;' + $env:Path }; npm.cmd run dev --prefix frontend -- --port 5173 --strictPort --open; exit $LASTEXITCODE"
if errorlevel 1 goto :failed
exit /b 0

:failed
echo WAYGO startup failed. See the output above.
pause
exit /b 1
