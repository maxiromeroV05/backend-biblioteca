#!/usr/bin/env bash
# Levanta la solución completa en orden (Linux / EC2). Requiere .env (ver .env.example).
set -euo pipefail
cd "$(dirname "$0")"
[ -f .env ] || { echo "Falta .env: copia .env.example a .env y completa los valores."; exit 1; }

docker compose -f docker-compose.kafka.yml up -d
docker compose -f docker-compose.yml up -d
docker compose -f docker-compose.kafka-ui.yml up -d
docker compose -f docker-compose.backend.yml up -d --build
docker compose -f docker-compose.edge.yml up -d --build

echo "Front local: http://localhost:8088 | Gateway: http://localhost:8090/gateway/health"
echo "Esperando la URL pública del túnel..."
sleep 20
docker logs biblioteca-tunnel 2>&1 | grep -o 'https://[a-z0-9-]*\.trycloudflare\.com' | tail -1
