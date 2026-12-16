# =====================================================================
# Levanta la solución completa (Windows PowerShell), lista para usar:
#   .\levantar-todo.ps1
# Si PowerShell bloquea scripts:  Set-ExecutionPolicy -Scope Process Bypass
#
# 1. Busca el repo del front junto a este (front_proyecto_cloud o front_proyecto_cloud-main).
# 2. Si no existe .env, lo crea con claves aleatorias (nunca se sube a git).
# 3. Compila las imágenes DE A UNA (en PCs de 8 GB compilar todo en paralelo se cuelga).
# 4. Levanta Kafka -> RabbitMQ -> Kafka UI -> microservicios + gateway -> front + túnel.
# =====================================================================
$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot

function Paso([string]$texto) { Write-Host "`n>>> $texto" -ForegroundColor Cyan }

function Docker-Compose([string[]]$argumentos) {
    docker compose @argumentos
    if ($LASTEXITCODE -ne 0) { throw "Falló: docker compose $($argumentos -join ' ')" }
}

# --- 0. Docker disponible ---------------------------------------------------
$dockerOk = $true
try {
    docker version --format "{{.Server.Version}}" *> $null
    if ($LASTEXITCODE -ne 0) { $dockerOk = $false }
} catch { $dockerOk = $false }
if (-not $dockerOk) { throw "Docker no responde. Abre Docker Desktop y espera a que diga 'Engine running'." }

# --- 1. Repo del front -------------------------------------------------------
$front = @("..\front_proyecto_cloud", "..\front_proyecto_cloud-main") |
    Where-Object { Test-Path (Join-Path $_ "package.json") } | Select-Object -First 1
if (-not $front) {
    throw "No encontré el front. Clónalo junto a este repo: git clone https://github.com/Francisco-dev-code/front_proyecto_cloud"
}
$env:FRONT_PATH = $front
Write-Host "Front: $front"

# --- 2. .env -----------------------------------------------------------------
if (-not (Test-Path .env)) {
    Paso "Creando .env con claves aleatorias (no se sube a git)"
    $clave = -join ((48..57) + (65..90) + (97..122) | Get-Random -Count 24 | ForEach-Object { [char]$_ })
    $cookie = -join ((65..90) | Get-Random -Count 32 | ForEach-Object { [char]$_ })
    $contenido = (Get-Content .env.example -Raw) `
        -replace "(?m)^RABBITMQ_PASSWORD=.*$", "RABBITMQ_PASSWORD=$clave" `
        -replace "(?m)^RABBITMQ_ERLANG_COOKIE=.*$", "RABBITMQ_ERLANG_COOKIE=$cookie"
    # UTF-8 sin BOM: docker compose no reconoce la primera variable si el archivo trae BOM.
    [IO.File]::WriteAllText((Join-Path $PSScriptRoot ".env"), $contenido, (New-Object Text.UTF8Encoding $false))
}

# --- 3. Compilar de a una imagen ----------------------------------------------
foreach ($servicio in "biblioteca-gateway", "biblioteca-api", "biblioteca-admin-kafka", "biblioteca-admin-rabbit") {
    Paso "Compilando $servicio"
    Docker-Compose @("-f", "docker-compose.backend.yml", "build", $servicio)
}
Paso "Compilando el front"
Docker-Compose @("-f", "docker-compose.edge.yml", "build")

# --- 4. Levantar ---------------------------------------------------------------
Paso "Kafka (3 ZooKeeper + 3 brokers)"
Docker-Compose @("-f", "docker-compose.kafka.yml", "up", "-d")
Paso "RabbitMQ (2 nodos)"
Docker-Compose @("-f", "docker-compose.yml", "up", "-d")
Paso "Kafka UI"
Docker-Compose @("-f", "docker-compose.kafka-ui.yml", "up", "-d")
Paso "Microservicios + gateway"
Docker-Compose @("-f", "docker-compose.backend.yml", "up", "-d", "--no-build")
Paso "Front + túnel público"
Docker-Compose @("-f", "docker-compose.edge.yml", "up", "-d", "--no-build")

# --- 5. URLs ---------------------------------------------------------------------
$ErrorActionPreference = "Continue"   # cloudflared escribe en stderr
Paso "Esperando la URL pública del túnel"
$url = $null
for ($i = 0; $i -lt 20 -and -not $url; $i++) {
    Start-Sleep -Seconds 3
    $url = docker logs biblioteca-tunnel 2>&1 | ForEach-Object { "$_" } |
        Select-String -Pattern "https://[a-z0-9-]+\.trycloudflare\.com" |
        ForEach-Object { $_.Matches[0].Value } | Select-Object -Last 1
}

Write-Host ""
Write-Host "Listo. Los microservicios tardan ~1-2 min más en responder." -ForegroundColor Green
Write-Host "  Front local   http://localhost:8088"
Write-Host "  Gateway       http://localhost:8090/gateway/health"
Write-Host "  Kafka UI      http://localhost:8085"
Write-Host "  RabbitMQ      http://localhost:15672 (usuario y clave en .env)"
if ($url) {
    Write-Host "  URL pública   $url" -ForegroundColor Yellow
    Write-Host "  (para el login con Google, agrega '$($url -replace 'https://','')' en Firebase > Authentication > Configuración > Dominios autorizados)"
} else {
    Write-Host "  URL pública: aún no disponible. Revisa con: docker logs biblioteca-tunnel 2>&1 | findstr trycloudflare"
}
