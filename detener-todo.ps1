# Detiene todos los contenedores sin borrar datos (Windows PowerShell).
#   .\detener-todo.ps1
Set-Location $PSScriptRoot
$front = @("..\frontend", "..\front_proyecto_cloud", "..\front_proyecto_cloud-main") |
    Where-Object { Test-Path (Join-Path $_ "package.json") } | Select-Object -First 1
if ($front) { $env:FRONT_PATH = $front }
foreach ($archivo in "docker-compose.edge.yml", "docker-compose.backend.yml", "docker-compose.kafka-ui.yml",
                     "docker-compose.yml", "docker-compose.kafka.yml") {
    Write-Host ">>> docker compose -f $archivo stop" -ForegroundColor Cyan
    docker compose -f $archivo stop
}
