#!/usr/bin/env bash
# Smoke tests del entorno (REQ-01): SM-1..SM-3 en JUnit dentro del contenedor `it`, y SM-4
# (limpieza) comprobado desde fuera de la JVM con `docker ps` sobre la etiqueta de Testcontainers.
#
#   bash scripts/smoke.sh            (desde delivery2/, en Git Bash o Linux)
#
# Exit code: 0 solo si SM-1..SM-3 pasan Y no queda ningún contenedor de Testcontainers vivo.
set -euo pipefail
export MSYS_NO_PATHCONV=1   # Git Bash: no reescribir /var/run/docker.sock ni rutas del contenedor

cd "$(dirname "$0")/.."
stamp=$(date +%Y%m%d-%H%M%S)
out="results/smoke-${stamp}.txt"
label="org.testcontainers=true"

log() { echo "$*" | tee -a "$out"; }

log "== smoke REQ-01 ${stamp} =="
log "-- contenedores Testcontainers ANTES:"
docker ps -a --filter "label=${label}" --format '{{.ID}} {{.Image}} {{.Status}}' | tee -a "$out"

set +e
docker compose run --rm it mvn -B test -Dgroups=smoke 2>&1 | tee -a "$out"
mvn_rc=${PIPESTATUS[0]}
set -e
log "-- mvn exit=${mvn_rc}"

# SM-4: Ryuk borra lo que quede cuando la JVM se desconecta (unos 10 s). Se espera hasta 60 s.
remaining=""
for _ in $(seq 1 30); do
  remaining=$(docker ps -a --filter "label=${label}" --format '{{.ID}} {{.Image}} {{.Status}}')
  [ -z "$remaining" ] && break
  sleep 2
done
log "-- contenedores Testcontainers DESPUÉS (SM-4):"
if [ -n "$remaining" ]; then
  echo "$remaining" | tee -a "$out"
  log "SM-4 FAIL: quedaron contenedores vivos"
  sm4_rc=1
else
  log "(ninguno)"
  log "SM-4 PASS: docker ps con label ${label} vacío"
  sm4_rc=0
fi
log "-- redes Testcontainers restantes:"
docker network ls --filter "label=${label}" --format '{{.ID}} {{.Name}}' | tee -a "$out"

log "== veredicto: SM-1..3 mvn=${mvn_rc}  SM-4=${sm4_rc} =="
[ "$mvn_rc" -eq 0 ] && [ "$sm4_rc" -eq 0 ]
