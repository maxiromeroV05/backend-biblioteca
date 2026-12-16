#!/usr/bin/env bash
# Levanta la solución completa (Linux / macOS / EC2):  ./levantar-todo.sh
# Mismo flujo que levantar-todo.ps1: detecta el front, crea .env si falta,
# compila de a una imagen y levanta en orden.
set -euo pipefail
cd "$(dirname "$0")"

docker version >/dev/null 2>&1 || { echo "Docker no responde."; exit 1; }

for d in ../front_proyecto_cloud ../front_proyecto_cloud-main; do
  if [ -f "$d/package.json" ]; then export FRONT_PATH="$d"; break; fi
done
[ -n "${FRONT_PATH:-}" ] || { echo "Clona el front junto a este repo: git clone https://github.com/Francisco-dev-code/front_proyecto_cloud"; exit 1; }
echo "Front: $FRONT_PATH"

if [ ! -f .env ]; then
  echo ">>> Creando .env con claves aleatorias (no se sube a git)"
  clave=$(LC_ALL=C tr -dc 'A-Za-z0-9' </dev/urandom | head -c 24)
  cookie=$(LC_ALL=C tr -dc 'A-Z' </dev/urandom | head -c 32)
  sed -e "s/^RABBITMQ_PASSWORD=.*/RABBITMQ_PASSWORD=$clave/" \
      -e "s/^RABBITMQ_ERLANG_COOKIE=.*/RABBITMQ_ERLANG_COOKIE=$cookie/" .env.example > .env
fi

for s in biblioteca-gateway biblioteca-api biblioteca-admin-kafka biblioteca-admin-rabbit; do
  echo ">>> Compilando $s"; docker compose -f docker-compose.backend.yml build "$s"
done
echo ">>> Compilando el front"; docker compose -f docker-compose.edge.yml build

docker compose -f docker-compose.kafka.yml up -d
docker compose -f docker-compose.yml up -d
docker compose -f docker-compose.kafka-ui.yml up -d
docker compose -f docker-compose.backend.yml up -d --no-build
docker compose -f docker-compose.edge.yml up -d --no-build

echo "Front local: http://localhost:8088 | Gateway: http://localhost:8090/gateway/health | Kafka UI: http://localhost:8085"
url=""
for i in $(seq 1 20); do
  sleep 3
  url=$(docker logs biblioteca-tunnel 2>&1 | grep -o 'https://[a-z0-9-]*\.trycloudflare\.com' | tail -1 || true)
  [ -n "$url" ] && break
done
echo "URL pública: ${url:-aún no disponible (docker logs biblioteca-tunnel)}"
