@echo off
setlocal
cd /d "%~dp0"
where docker >nul 2>nul || (echo Install and start Docker Desktop first. Tempo is optional. & pause & exit /b 1)
docker run --rm --name docnexus-tempo -p 127.0.0.1:3200:3200 -p 127.0.0.1:4318:4318 --mount "type=bind,source=%CD%\monitoring\tempo.yml,target=/etc/tempo.yml,readonly" grafana/tempo:2.7.2 -config.file=/etc/tempo.yml
pause
