@echo off
rem Sets a new password for the single local Locie account (forgot-password recovery).
setlocal
cd /d "%~dp0"
if not exist "target\locie-0.0.1-SNAPSHOT.jar" (
  echo Target jar not found. Building the backend first...
  call mvnw.cmd -q -DskipTests package || exit /b 1
)
java -jar target\locie-0.0.1-SNAPSHOT.jar --reset-password
set "CODE=%ERRORLEVEL%"
if "%~1"=="" pause
exit /b %CODE%
