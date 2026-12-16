# Levanta la solución completa en orden (Windows PowerShell). Requiere .env (ver .env.example).
#   .\levantar-todo.ps1
$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot
if (-not (Test-Path .env)) { throw "Falta .env: copia .env.example a .env y completa los valores." }

# Ejecuta un docker compose y se detiene si falla (PowerShell no corta solo con comandos externos).
function Compose([string]$archivo, [string[]]$extra = @()) {
    Write-Host "`n>>> docker compose -f $archivo up -d $extra" -ForegroundColor Cyan
    docker compose -f $archivo up -d @extra
    if ($LASTEXITCODE -ne 0) { throw "Falló $archivo. Revisa el error de arriba." }
}

Compose docker-compose.kafka.yml
Compose docker-compose.yml
Compose docker-compose.kafka-ui.yml
Compose docker-compose.backend.yml @("--build")
Compose docker-compose.edge.yml @("--build")

Write-Host "`nFront local:   http://localhost:8088"
Write-Host "Gateway:       http://localhost:8090/gateway/health"
Write-Host "Kafka UI:      http://localhost:8085"
Write-Host "RabbitMQ:      http://localhost:15672"
Write-Host "URL publica (esperar ~20 s):"
Start-Sleep -Seconds 20
# cloudflared escribe en stderr: no tratarlo como error del script.
$ErrorActionPreference = "Continue"
docker logs biblioteca-tunnel 2>&1 | ForEach-Object { "$_" } | Select-String -Pattern "https://[a-z0-9-]+\.trycloudflare\.com" | ForEach-Object { $_.Matches[0].Value } | Select-Object -Last 1
