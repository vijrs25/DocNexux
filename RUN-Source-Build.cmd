@echo off
cd /d "%~dp0"
if not exist "backend\target\docnexus-5.1.0.jar" (
 echo Run BUILD-From-Source.cmd first.
 pause
 exit /b 1
)
echo Open http://127.0.0.1:8765 when startup completes.
java -Xms64m -Xmx768m -jar "backend\target\docnexus-5.1.0.jar"
pause
