@echo off
rem Starts the app with the Java in the java folder. What it says goes into editotsu.log.
cd /d "%~dp0"
set "JAVA="
if exist "java\bin\javaw.exe" set "JAVA=java"
rem A Java zip has one more folder inside. Unpacked as it is, that is fine too.
if not defined JAVA for /d %%d in ("java\*") do if exist "%%d\bin\javaw.exe" set "JAVA=%%d"
if not defined JAVA goto missing
"%JAVA%\bin\java.exe" -version 2>&1 | findstr /r "version..25" >nul
if errorlevel 1 goto missing
start "" /b "%JAVA%\bin\javaw.exe" --enable-native-access=ALL-UNNAMED %EDITOTSU_OPTIONS% "-Deditotsu.folder=%~dp0." "-Dcompose.application.resources.dir=%~dp0resources" -cp "app\*" ani.dantotsu.desktop.MainKt > editotsu.log 2>&1
exit /b

:missing
echo Editotsu needs Java 25. Unpack a Windows x64 JRE 25 into this folder:
echo %~dp0java
pause
