#!/usr/bin/env bash
# QS-3: candidatos de las herramientas y del equipo. NO deciden el veredicto (Lab 4 §7.2): cada hallazgo se
# confirma con un exploit reproducible o se descarta como falso positivo en la tabla de triage (evidence/qs-3.md).
#   bash quality/qs-3/herramientas.sh          # con el sistema desplegado (base)
# Deja en results/qs-3/<fecha>-herramientas/: zap.html/zap.log (DAST pasivo), trivy-imagen.txt y
# trivy-config.txt (SCA de la imagen y de la configuración) y x18.* (candidato propio D3:X18).
set -uo pipefail
export MSYS_NO_PATHCONV=1                  # Git Bash: no convertir /var/run/docker.sock ni rutas de contenedor
cd "$(dirname "$0")/../.."
FECHA=$(date +%Y%m%d-%H%M%S)
OUT="results/qs-3/$FECHA-herramientas"
mkdir -p "$OUT"
bash scripts/entorno.sh > "$OUT/entorno.txt" || { echo "sistema no desplegado: INCONCLUSO"; exit 3; }
TRIVY=aquasec/trivy:0.58.1                 # misma versión del laboratorio (E3.3)
IMAGEN=${KC_IMAGE:-team-f/keycloak:999.0.0-SNAPSHOT-d22c7c58}

echo "== DAST: ZAP baseline (pasivo: rastrea y mira respuestas, no ataca)"
docker compose run --rm zap zap-baseline.py -t http://lb:8080/realms/team-f/account \
  -r "qs-3/$FECHA-herramientas/zap.html" -I > "$OUT/zap.log" 2>&1
grep -E '^(WARN|FAIL)-NEW|^FAIL-NEW:' "$OUT/zap.log"

echo "== SCA: Trivy sobre la imagen de Keycloak"
docker run --rm -v /var/run/docker.sock:/var/run/docker.sock "$TRIVY" \
  image --severity HIGH,CRITICAL --ignore-unfixed "$IMAGEN" > "$OUT/trivy-imagen.txt" 2>&1
grep -E '^Total:|^[^ ].*\(.*\)$' "$OUT/trivy-imagen.txt" | head -20

echo "== SCA: Trivy sobre la configuración de despliegue (docker-compose, overlays)"
SRC=$(pwd -W 2>/dev/null || pwd)           # en Git Bash, C:/... para que Docker Desktop monte bien
docker run --rm -v "$SRC:/src" "$TRIVY" config --severity HIGH,CRITICAL /src > "$OUT/trivy-config.txt" 2>&1
grep -E 'Failures:|AVD-' "$OUT/trivy-config.txt" | head -20

echo "== Candidato propio D3:X18 (revelación del estado de la cuenta)"
python quality/qs-3/x18.py "$OUT"
echo "Resultados: $OUT  -> clasificar cada hallazgo en la tabla de triage de evidence/qs-3.md"
