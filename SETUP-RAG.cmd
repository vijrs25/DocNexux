@echo off
setlocal
where ollama >nul 2>nul || (echo Install Ollama for Windows from https://ollama.com/download/windows first. & pause & exit /b 1)
echo Downloading local models. Internet is needed only for setup.
ollama pull nomic-embed-text
if errorlevel 1 goto failed
ollama pull qwen2.5:1.5b
if errorlevel 1 goto failed
echo Models ready. Keep Ollama running. Launch DocNexus and build the index.
pause
exit /b 0
:failed
echo Start Ollama Desktop first and retry this setup.
pause
exit /b 1
