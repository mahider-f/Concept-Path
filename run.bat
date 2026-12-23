@echo off
setlocal
cd /d "%~dp0"
if exist "%JAVA_HOME%\bin\javac.exe" set "PATH=%JAVA_HOME%\bin;%PATH%"
where javac >nul 2>nul
if errorlevel 1 goto jdk
if not exist "lib\common\pdfbox-app-3.0.7.jar" goto missing
if not exist "lib\common\gson-2.13.2.jar" goto missing
if not exist "lib\win\javafx-controls-21.0.5-win.jar" goto missing
if not exist "lib\common\sqlite-jdbc-3.46.1.0.jar" goto missing
if not exist "out\classes" mkdir "out\classes"
set "entry=app.ui.DesktopApp"
set "source=src\main\java\app\ui\DesktopApp.java"
if /i "%~1"=="test" (
 set "entry=app.AllTests"
 set "source=src\test\java\app\AllTests.java"
)
if /i "%~1"=="smoke" (
 set "entry=app.ui.DesktopSmoke"
 set "source=src\test\java\app\ui\DesktopSmoke.java"
)
echo Starting ConceptPath...
javac --release 17 -encoding UTF-8 --module-path "lib\win" --add-modules javafx.controls -cp "lib\common\*" -sourcepath "src\main\java;src\test\java" -d "out\classes" "%source%"
if errorlevel 1 goto jdk
java --module-path "lib\win" --add-modules javafx.controls -cp "out\classes;src\main\resources;lib\common\*" %entry%
if errorlevel 1 goto failed
exit /b 0
:jdk
echo Compilation failed. Check the error above and use a 64-bit JDK 17 or newer.

goto failed
:missing
echo Please extract the entire ZIP, including both lib subfolders, before running.
:failed
if "%~1"=="" pause
exit /b 1
