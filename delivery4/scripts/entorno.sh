#!/usr/bin/env bash
# Describe el entorno de una corrida (PDF §3.3). Lee lo que REALMENTE está corriendo, no lo configurado.
#   bash scripts/entorno.sh > results/qs-N/<fecha>/entorno.txt
set -euo pipefail
cd "$(dirname "$0")/.."

ids=$(docker compose ps -q)
[[ -n "$ids" ]] || { echo "El sistema no está desplegado: docker compose up -d --wait" >&2; exit 3; }

echo "fecha=$(date -Is)"
echo "commit=$(git rev-parse HEAD)"
echo "cambios_sin_commit=$(git status --porcelain -- . ':!results' | wc -l)"
echo "so=$(uname -sr)"
docker info --format 'docker={{.ServerVersion}} cpus={{.NCPU}} memoria_bytes={{.MemTotal}} ({{.OperatingSystem}})'
echo "--- overlays activos, por contenedor"
for id in $ids; do
  IFS=, read -ra archivos <<< "$(docker inspect "$id" --format '{{index .Config.Labels "com.docker.compose.project.config_files"}}')"
  echo "$(docker inspect "$id" --format '{{.Name}}') $(printf '%s ' "${archivos[@]##*[\\/]}")"
done
echo "--- contenedores: imagen, id, límites"
docker inspect $ids --format '{{.Name}} {{.Config.Image}} {{.Image}} nanocpus={{.HostConfig.NanoCpus}} memoria={{.HostConfig.Memory}}'
echo "--- comando de Keycloak"
docker inspect $(docker compose ps -q keycloak) --format '{{.Name}} {{json .Config.Cmd}}'
echo "--- otros contenedores encendidos en la máquina (compiten por CPU)"
docker ps --format '{{.Names}}' | grep -v '^team-f-delivery4-' || echo "ninguno"
