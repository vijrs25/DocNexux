@echo off
setlocal
cd /d "%~dp0monitoring"
if not exist "bin\prometheus.exe" (echo Put prometheus.exe in monitoring\bin. See monitoring\README.md. & pause & exit /b 1)
if not exist "bin\loki-windows-amd64.exe" (echo Put loki-windows-amd64.exe in monitoring\bin. & pause & exit /b 1)
if not exist "grafana\bin\grafana-server.exe" (echo Extract Grafana distribution into monitoring\grafana. & pause & exit /b 1)
start "DocNexus Prometheus" cmd /k "bin\prometheus.exe --config.file=prometheus.yml --storage.tsdb.path=prometheus-data --storage.tsdb.retention.time=7d --web.listen-address=127.0.0.1:9090"
start "DocNexus Loki" cmd /k "bin\loki-windows-amd64.exe --config.file=loki.yml"
set "GF_SERVER_HTTP_ADDR=127.0.0.1"
set "GF_SERVER_HTTP_PORT=3000"
set "GF_PATHS_PROVISIONING=%CD%\provisioning"
set "GF_ANALYTICS_REPORTING_ENABLED=false"
set "GF_ANALYTICS_CHECK_FOR_UPDATES=false"
start "DocNexus Grafana" cmd /k "grafana\bin\grafana-server.exe --homepath grafana"
echo Open http://127.0.0.1:3000 after startup. Import DocNexus-Grafana.json.
echo Close each console to stop its service. Launch START-DocNexus-With-Loki.cmd for log forwarding.
pause
