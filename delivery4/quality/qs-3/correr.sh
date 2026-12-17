#!/usr/bin/env bash
# QS-3: 3 repeticiones del ataque, cada una desde un despliegue limpio (contador de fallos en cero).
#   bash quality/qs-3/correr.sh base                  # configuración por defecto: primer veredicto
#   bash quality/qs-3/correr.sh bloqueo               # táctica: overlay qs-3-bloqueo.yml, MISMO estímulo
#   bash quality/qs-3/correr.sh bloqueo variacion     # variación: 30 fallos, pausa de 65 s y la correcta
#   bash quality/qs-3/correr.sh base ataque deploy/overlays/qs-2-cpu4.yml   # con tácticas de otros (REQ-04)
# Por repetición: down -v, up, control (la contraseña correcta entra), down -v, up, entorno, ataque.
# El control deja un login exitoso; por eso se vuelve a desplegar antes del ataque (REQ-02).
# Exit: 0 si las 3 pasan · 1 si alguna falla · 3 si alguna es inconclusa.
set -uo pipefail
cd "$(dirname "$0")/../.."
modo=${1:?base | bloqueo}
estimulo=${2:-ataque}
shift $(( $# < 2 ? $# : 2 ))
COMPOSE=(-f docker-compose.yml)
if [[ $modo == bloqueo ]]; then
  python quality/qs-3/realm-bloqueo.py || exit 3
  COMPOSE+=(-f deploy/overlays/qs-3-bloqueo.yml)
elif [[ $modo != base ]]; then
  echo "modo desconocido: $modo (base | bloqueo)"; exit 2
fi
for overlay in "$@"; do COMPOSE+=(-f "$overlay"); done
case $estimulo in
  ataque)    ARGS=(--intentos 100 --correcta 50 --ritmo 1.5) ;;               # el estímulo de QS-3
  variacion) ARGS=(--intentos 31 --correcta 31 --ritmo 1.5 --pausa 31:65) ;;  # vuelve al vencer el bloqueo (60 s)
  *) echo "estímulo desconocido: $estimulo (ataque | variacion)"; exit 2 ;;
esac

OUT="results/qs-3/$(date +%Y%m%d-%H%M%S)-$modo-$estimulo"
desplegar() {
  docker compose "${COMPOSE[@]}" down -v >/dev/null 2>&1
  docker compose "${COMPOSE[@]}" up -d --wait >/dev/null 2>&1
}
final=0
for i in 1 2 3; do
  mkdir -p "$OUT/$i"
  echo "== QS-3 $modo/$estimulo, repetición $i: desplegando"
  desplegar || { echo "el sistema no arrancó: INCONCLUSO"; final=3; continue; }
  python quality/qs-3/ataque.py "$OUT/$i" --control || { echo "control fallido: INCONCLUSO"; final=3; continue; }
  desplegar || { echo "el sistema no arrancó: INCONCLUSO"; final=3; continue; }
  bash scripts/entorno.sh > "$OUT/$i/entorno.txt"
  echo "== QS-3 $modo/$estimulo, repetición $i: ataque"
  python quality/qs-3/ataque.py "$OUT/$i" "${ARGS[@]}"; rc=$?
  (( rc > final )) && final=$rc
done
grep -H 'logins exitosos\|correcta:\|QS-3' "$OUT"/*/resumen.txt > "$OUT/resumen-3.txt" 2>/dev/null
docker compose "${COMPOSE[@]}" down -v >/dev/null 2>&1
echo "Resultados: $OUT (exit $final)"; exit $final
