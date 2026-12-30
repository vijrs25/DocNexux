@echo off
setlocal
cd /d "%~dp0"
where java >nul 2>nul || (echo Install JDK 17 or newer. & pause & exit /b 1)
where mvn >nul 2>nul || (echo Install Apache Maven 3.9+ and place it on PATH. & pause & exit /b 1)
where npm >nul 2>nul || (echo Install Node.js 22 LTS and npm. & pause & exit /b 1)
pushd frontend
call npm ci --no-audit --no-fund
if errorlevel 1 goto :failed
call npm run build
if errorlevel 1 goto :failed
popd
if exist "backend\src\main\resources\static" rmdir /s /q "backend\src\main\resources\static"
mkdir "backend\src\main\resources\static"
xcopy /e /i /y "frontend\dist\docnexus\browser\*" "backend\src\main\resources\static\" >nul
if errorlevel 1 goto :endfailed
pushd backend
call mvn clean package
if errorlevel 1 goto :failed
popd
copy /y "backend\target\classes\io\docnexus\PdfContent.class" "runtime\classes\io\docnexus\PdfContent.class" >nul
if errorlevel 1 goto :endfailed
echo Build successful. Run RUN-Source-Build.cmd to start the new JAR.
pause
exit /b 0
:failed
popd
:endfailed
echo Build failed. See error above.
pause
exit /b 1
