#!/usr/bin/env bash
# QS-1 y QS-2: N repeticiones, cada una desde un despliegue limpio y con calentamiento no medido.
#   bash quality/qs-1/correr.sh qs-1 base                                   # 20 usuarios virtuales
#   bash quality/qs-1/correr.sh qs-2 base                                   # 200 usuarios virtuales
#   bash quality/qs-1/correr.sh qs-2 cpu4 deploy/overlays/qs-2-cpu4.yml     # con una táctica
# Variables: VUS, REPETICIONES (3), DURACION_S (60), CALENTAMIENTO_S (30), USUARIOS (1000, lo que hay en el realm).
# Exit: 0 PASS · 1 FAIL · 3 INCONCLUSO.
set -uo pipefail
cd "$(dirname "$0")/../.."
escenario=${1:?qs-1 | qs-2}
etiqueta=${2:?nombre de la corrida}
shift 2
COMPOSE=(docker compose -f docker-compose.yml)
for overlay in "$@"; do COMPOSE+=(-f "$overlay"); done

[[ $escenario == qs-2 ]] && VUS=${VUS:-200} || VUS=${VUS:-20}
REPETICIONES=${REPETICIONES:-3}
DURACION_S=${DURACION_S:-60}
CALENTAMIENTO_S=${CALENTAMIENTO_S:-30}
USUARIOS=${USUARIOS:-1000}
SALIDA="$escenario/$(date +%Y%m%d-%H%M%S)-$etiqueta"
OUT="results/$SALIDA"
PYTHON=$(command -v python || command -v python3)

# Muestrea consumo y frenado de CPU mientras exista el archivo de marca.
muestrear() {
  local carpeta=$1
  echo "epoch,contenedor,cpu,memoria" > "$carpeta/stats.csv"
  echo "epoch,contenedor,nr_periods,nr_throttled" > "$carpeta/cpu-stat.csv"
  while [[ -f "$carpeta/.muestreando" ]]; do
    docker stats --no-stream --format '{{.Name}},{{.CPUPerc}},{{.MemUsage}}' 2>/dev/null |
      grep -E '^team-f-delivery4-' | sed "s/^/$(date +%s),/" >> "$carpeta/stats.csv"
    for contenedor in $("${COMPOSE[@]}" ps -q keycloak kc-db); do
      nombre=$(docker inspect "$contenedor" --format '{{.Name}}')
      MSYS_NO_PATHCONV=1 docker exec "$contenedor" cat /sys/fs/cgroup/cpu.stat 2>/dev/null |
        awk -v epoch="$(date +%s)" -v nombre="${nombre#/}" \
          '$1=="nr_periods"{periodos=$2} $1=="nr_throttled"{frenados=$2} END{print epoch","nombre","periodos","frenados}' \
          >> "$carpeta/cpu-stat.csv"
    done
  done
}

for repeticion in $(seq 1 "$REPETICIONES"); do
  carpeta="$OUT/$repeticion"
  mkdir -p "$carpeta"
  echo "== $escenario, $etiqueta, $VUS usuarios, repetición $repeticion"
  "${COMPOSE[@]}" down -v >/dev/null 2>&1
  "${COMPOSE[@]}" up -d --wait > "$carpeta/despliegue.log" 2>&1 || { echo "el sistema no arrancó: INCONCLUSO"; exit 3; }
  "${COMPOSE[@]}" run --rm -T -e USUARIOS="$USUARIOS" k6 run base/verificar.js > "$carpeta/verificar.log" 2>&1 ||
    { echo "la base no es la esperada (ver $carpeta/verificar.log): INCONCLUSO"; exit 3; }
  bash scripts/entorno.sh > "$carpeta/entorno.txt"
  touch "$carpeta/.muestreando"
  muestrear "$carpeta" &
  muestreo=$!
  inicio=$(date +%s)
  "${COMPOSE[@]}" run --rm -T --name team-f-delivery4-k6 -e VUS="$VUS" -e DURACION_S="$DURACION_S" \
    -e CALENTAMIENTO_S="$CALENTAMIENTO_S" -e UMBRAL_P95_MS="${UMBRAL_P95_MS:-250}" -e SALIDA="$SALIDA/$repeticion" \
    k6 run --quiet qs-1/load.js > "$carpeta/k6.log" 2>&1
  exit_k6=$?
  rm -f "$carpeta/.muestreando"
  wait "$muestreo"
  # Del balanceador se guarda lo que explica un error: cambios de estado de las instancias y códigos HTTP.
  "${COMPOSE[@]}" logs lb --no-log-prefix --timestamps > "$carpeta/.lb-completo.log" 2>&1
  { grep -E ' is (UP|DOWN)|no server available' "$carpeta/.lb-completo.log"
    echo "--- peticiones por código HTTP (incluye base/verificar.js y el calentamiento)"
    grep -oE ' [0-9/+-]+ [0-9]{3} [0-9+]+ - - ' "$carpeta/.lb-completo.log" | awk '{print $2}' | sort | uniq -c
  } > "$carpeta/lb.log"
  rm -f "$carpeta/.lb-completo.log"
  "$PYTHON" quality/qs-1/resumir.py corrida "$carpeta" "$inicio" "$exit_k6"
done

"$PYTHON" quality/qs-1/resumir.py total "$OUT"
final=$?
"${COMPOSE[@]}" down -v >/dev/null 2>&1
echo "Resultados: $OUT (exit $final)"
exit "$final"
