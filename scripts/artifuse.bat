@echo off
setlocal enabledelayedexpansion

where java >nul 2>&1
if %errorlevel% neq 0 (
    echo Error: Java 17 or later is required.
    echo Download from https://adoptium.net
    exit /b 1
)

for /f "tokens=3" %%v in ('java -version 2^>^&1 ^| findstr /i "version"') do (
    set JAVA_VER=%%v
)
set JAVA_VER=%JAVA_VER:"=%
for /f "delims=." %%m in ("%JAVA_VER%") do set JAVA_MAJOR=%%m
if %JAVA_MAJOR% LSS 17 (
    echo Error: Java 17 or later is required ^(found Java %JAVA_MAJOR%^).
    echo Download from https://adoptium.net
    exit /b 1
)

set ARTIFUSE_HOME=%USERPROFILE%\.artifuse
set PASS_ARGS=

:loop
if "%~1"=="" goto endloop

if "%~1"=="--clean" (
    echo Cleaning ArtiFuse cache and database...
    if exist "%ARTIFUSE_HOME%\cache" rd /s /q "%ARTIFUSE_HOME%\cache"
    if exist "%ARTIFUSE_HOME%\db.mv.db" del /f /q "%ARTIFUSE_HOME%\db.mv.db"
    if exist "%ARTIFUSE_HOME%\db.trace.db" del /f /q "%ARTIFUSE_HOME%\db.trace.db"
    echo Done.
    shift
    goto loop
)

if "%~1"=="--port" (
    set PASS_ARGS=!PASS_ARGS! --server.port=%~2
    shift
    shift
    goto loop
)

set PASS_ARGS=!PASS_ARGS! %~1
shift
goto loop

:endloop
java -jar "%~dp0artifuse.jar" %PASS_ARGS%
