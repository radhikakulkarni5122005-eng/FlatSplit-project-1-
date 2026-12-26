@echo off
rem FlatSplit launcher for Windows.  Double-click, or run:  run.bat
rem If your MySQL root password is not "root", first run:  set DB_PASS=yourpassword
cd /d "%~dp0"
if not exist out mkdir out
javac -encoding UTF-8 -d out -sourcepath src src\com\billsplitter\web\WebApp.java src\com\billsplitter\Main.java
if errorlevel 1 (echo. & echo Compile failed. Is JDK 21 or newer installed? Check:  javac -version & pause & exit /b 1)
copy /y resources\schema.sql out\ >nul
echo.
echo Starting FlatSplit... open http://localhost:8080 in your browser. Keep this window open.
java -Dstdout.encoding=UTF-8 -cp "out;lib/*" com.billsplitter.web.WebApp
echo.
echo The server stopped. Read the error above (MySQL not running? wrong password?).
pause
