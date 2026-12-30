@echo off
setlocal
cd /d "%~dp0"
if defined DOCNEXUS_TESSERACT if exist "%DOCNEXUS_TESSERACT%" goto custom
where tesseract >nul 2>nul && goto pathfound
if exist "%ProgramFiles%\Tesseract-OCR\tesseract.exe" goto defaultfound
echo Tesseract not detected. Install Tesseract 5 x64 with English language data.
echo See https://tesseract-ocr.github.io/tessdoc/Installation.html
pause
exit /b 1
:custom
"%DOCNEXUS_TESSERACT%" --list-langs
goto done
:pathfound
tesseract --list-langs
goto done
:defaultfound
"%ProgramFiles%\Tesseract-OCR\tesseract.exe" --list-langs
:done
echo Confirm eng is listed. Start DocNexus.
pause
