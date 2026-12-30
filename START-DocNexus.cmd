@echo off
setlocal
cd /d "%~dp0"
where java >nul 2>nul
if errorlevel 1 (
  echo Java not found. Install a 64-bit JDK 17 or newer and add Java to PATH.
  pause
  exit /b 1
)
if not exist "runtime\classes\io\docnexus\DocNexusApplication.class" (
  echo Prebuilt runtime missing. Run BUILD-From-Source.cmd first.
  pause
  exit /b 1
)
echo.
echo  DocNexus 6.0
echo  http://127.0.0.1:8765
echo  Keep this window open. Press Ctrl+C to stop.
echo.
start "" /b powershell.exe -NoProfile -Command "$u='http://127.0.0.1:8765'; for($i=0;$i -lt 30;$i++){try{$r=Invoke-RestMethod -Uri ($u+'/api/health') -Headers @{'X-DocNexus'='1'} -TimeoutSec 2; if($r.status -eq 'UP'){Start-Process $u; break}}catch{Start-Sleep -Seconds 1}}"
java -Xms64m -Xmx768m -cp "runtime\classes;runtime\lib\*" io.docnexus.DocNexusApplication
if errorlevel 1 echo Server failed. Check Java version and whether port 8765 is in use.
pause
