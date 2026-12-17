#!/usr/bin/env bash
# QS-4: 3 repeticiones, cada una desde un despliegue limpio.
#   bash quality/qs-4/correr.sh base                       # 1 instancia; el cambio se aplica con un "up"
#   bash quality/qs-4/correr.sh replicas [overlay-cambio]  # táctica: 2 instancias, de a una
#   bash quality/qs-4/correr.sh base qs-4-metricas deploy/overlays/qs-2-cpu4.yml   # con tácticas de otros (REQ-04)
# Exit: 0 si las 3 pasan · 1 si alguna falla · 3 si alguna es inconclusa.
set -uo pipefail
cd "$(dirname "$0")/../.."
modo=${1:?base | replicas}
cambio=${2:-qs-4-metricas}
shift $(( $# < 2 ? $# : 2 ))
BASE=(-f docker-compose.yml)
[[ $modo == replicas ]] && BASE+=(-f deploy/overlays/qs-4-replicas.yml)
for overlay in "$@"; do BASE+=(-f "$overlay"); done
OUT="results/qs-4/$(date +%Y%m%d-%H%M%S)-$modo-$cambio"
final=0
for i in 1 2 3; do
  docker compose "${BASE[@]}" down -v >/dev/null 2>&1
  docker compose "${BASE[@]}" up -d --wait >/dev/null 2>&1 || { echo "el sistema no arrancó: INCONCLUSO"; exit 3; }
  mkdir -p "$OUT/$i"; bash scripts/entorno.sh > "$OUT/$i/entorno-antes.txt"
  if [[ $modo == base ]]; then
    despliegue=(docker compose "${BASE[@]}" -f "deploy/overlays/$cambio.yml" up -d --wait)
  else
    despliegue=(bash quality/qs-4/desplegar-progresivo.sh "deploy/overlays/$cambio.yml" "$@")
  fi
  echo "== $modo, repetición $i: ${despliegue[*]}"
  python quality/qs-4/observador.py "$OUT/$i" -- "${despliegue[@]}"; rc=$?
  bash scripts/entorno.sh > "$OUT/$i/entorno-despues.txt"
  docker compose logs lb --no-log-prefix --timestamps > "$OUT/$i/lb.log" 2>&1
  # ¿quedó activo el cambio en TODAS las instancias? Se mira su efecto, no solo la variable.
  for c in $(docker compose ps -q keycloak); do
    docker inspect "$c" --format '{{.Name}}'
    echo "  /metrics: $(docker exec "$c" bash -c "exec 3<>/dev/tcp/127.0.0.1/9000; printf 'GET /metrics HTTP/1.1\r\nHost: x\r\nConnection: close\r\n\r\n' >&3; head -1 <&3" | tr -d '\r')"
    echo "  último registro: $(docker logs --tail 1 "$c" 2>&1 | cut -c1-60)"
  done | tee "$OUT/$i/cambio-activo.txt"
  (( rc > final )) && final=$rc
done
grep -H 'QS-4\|logins fallidos\|ventana\|duración' "$OUT"/*/resumen.txt > "$OUT/resumen-3.txt"
docker compose "${BASE[@]}" down -v >/dev/null 2>&1
echo "Resultados: $OUT (exit $final)"; exit $final
