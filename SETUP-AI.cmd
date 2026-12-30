@echo off
setlocal
cd /d "%~dp0"
echo DocNexus 5.1 - one-time AI setup
echo Python 3.11 or 3.12 (64-bit) and internet are required for this setup only.
echo Models are included. No images will be uploaded.
if exist "ai\.ready" del "ai\.ready"
if exist "ai\.venv\Scripts\python.exe" goto install
where py >nul 2>nul
if errorlevel 1 goto try_python
py -3.12 -m venv "ai\.venv"
if not errorlevel 1 goto install
py -3.11 -m venv "ai\.venv"
if not errorlevel 1 goto install
:try_python
where python >nul 2>nul || goto missing
python -c "import sys; assert sys.version_info[:2] in [(3,11),(3,12)]"
if errorlevel 1 goto missing
python -m venv "ai\.venv"
if errorlevel 1 goto failed
:install
"ai\.venv\Scripts\python.exe" -m pip install --disable-pip-version-check -r "ai\requirements.txt"
if errorlevel 1 goto failed
echo Installing optional Windows DirectML GPU provider...
"ai\.venv\Scripts\python.exe" -m pip install --disable-pip-version-check onnxruntime-directml==1.20.1
if errorlevel 1 echo GPU provider installation failed. CPU mode will still work.
"ai\.venv\Scripts\python.exe" -c "import sys;sys.path.insert(0,'ai');from analyzer import Faces; f=Faces(False);print('CPU face model loaded successfully')"
if errorlevel 1 goto failed
"ai\.venv\Scripts\python.exe" -c "import fastapi,uvicorn;print('FastAPI document engine loaded')"
if errorlevel 1 goto failed
echo READY>"ai\.ready"
echo For scanned documents install Tesseract 5 x64 with English language data. See README.
echo AI engine ready. Start DocNexus and scan a folder.
pause
exit /b 0
:missing
echo Please install Python 3.12 x64 from python.org and enable the Python launcher or PATH.
pause
exit /b 1
:failed
echo Setup failed. Read the pip error above, then rerun this script.
pause
exit /b 1
