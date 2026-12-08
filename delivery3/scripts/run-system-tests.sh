#!/usr/bin/env bash
# REQ-09 — Un comando: corre la suite de sistema contra el sistema YA desplegado y guarda la evidencia.
#
#   docker compose up -d --wait                      # 1) desplegar (un comando, REQ-01)
#   bash scripts/run-system-tests.sh                 # 2) toda la suite (API + UI)
#   bash scripts/run-system-tests.sh -k ui_scenarios # cualquier filtro de pytest
#   bash scripts/run-system-tests.sh --label E1.1    # etiqueta la carpeta (la usan los experimentos)
#
# Deja en results/<yyyymmdd-hhmmss>[-etiqueta]/: pytest.log, veredictos.txt/json (PASS/FAIL/INCONCLUSO
# por caso), trazabilidad.txt (FR -> tests -> veredictos), entorno.txt (imágenes, commit, exit) y una
# captura .png por cada escenario de UI que falla.
#
# Exit: 0 todo PASS · 1 algún FAIL · 3 todo INCONCLUSO (el sistema no estaba disponible) · otro: error.
set -uo pipefail
cd "$(dirname "$0")/.."

LABEL=""
if [[ "${1:-}" == "--label" ]]; then LABEL="-$2"; shift 2; fi
RUN_ID="$(date +%Y%m%d-%H%M%S)${LABEL}"
OUT="results/$RUN_ID"
mkdir -p "$OUT"
KC_IMAGE_USED="${KC_IMAGE:-team-f/keycloak:999.0.0-SNAPSHOT-d22c7c58}"

{
  echo "corrida=$RUN_ID"
  echo "fecha=$(date -Is)"
  echo "commit_repo=$(git rev-parse HEAD 2>/dev/null)"
  echo "imagen_keycloak=$KC_IMAGE_USED $(docker image inspect "$KC_IMAGE_USED" --format '{{.Id}}' 2>/dev/null)"
  echo "imagen_runner=$(docker image inspect team-f-delivery3/system-tests:py3.12-selenium-4.27.1 --format '{{.Id}}' 2>/dev/null)"
  echo "args=$*"
  echo "--- docker compose ps"
  docker compose ps --format '{{.Service}}  {{.Image}}  {{.Status}}' 2>&1
} > "$OUT/entorno.txt"

docker compose --profile tests run --rm -T -e RUN_ID="$RUN_ID" system-tests -v -rs "$@" 2>&1 \
  | grep -v '^ Container ' | tee "$OUT/pytest.log"
rc=${PIPESTATUS[0]}

if [[ $rc -eq 0 && -f "$OUT/veredictos.txt" ]] && ! grep -qE '^(PASS|FAIL)' "$OUT/veredictos.txt"; then
  rc=3   # nada se pudo ejecutar: veredicto inconcluso, no "verde"
fi
echo "exit=$rc" >> "$OUT/entorno.txt"
echo
echo "Resultados: $OUT  (exit $rc)"
exit $rc
