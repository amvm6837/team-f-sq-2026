#!/usr/bin/env bash
# REQ-04: una fila de la matriz. Corre los escenarios y la suite de D3 con las tácticas de la fila.
#   bash scripts/regresion-cruzada.sh base
#   bash scripts/regresion-cruzada.sh qs-2 deploy/overlays/qs-2-cpu4.yml
#   bash scripts/regresion-cruzada.sh qs-3 deploy/overlays/qs-3-bloqueo.yml
#   bash scripts/regresion-cruzada.sh qs-4 deploy/overlays/qs-4-replicas.yml
#   bash scripts/regresion-cruzada.sh todas deploy/overlays/qs-2-cpu4.yml deploy/overlays/qs-3-bloqueo.yml deploy/overlays/qs-4-replicas.yml
# ESCENARIOS elige qué se corre (por defecto: qs-1 qs-2 qs-3 qs-4 qs-5 qs-6 suite).
# QS-3 y QS-4 activan su táctica por modo (bloqueo, replicas): el script lo traduce desde la lista de overlays.
# QS-5 y QS-6 no se rehacen: se comprueba que la segunda verificación sigue pasando (REQ-04, tarea 3).
# Deja la fila en results/regresion-cruzada/<fecha>-<fila>.txt. Exit: el peor de la fila (3 > 1 > 0).
set -uo pipefail
cd "$(dirname "$0")/.."
fila=${1:?nombre de la fila}
shift
overlays=("$@")
ESCENARIOS=${ESCENARIOS:-qs-1 qs-2 qs-3 qs-4 qs-5 qs-6 suite}

# Lo que no pasa por -f (suite, QS-5, QS-6, entorno.sh) toma los overlays de aquí.
export COMPOSE_PATH_SEPARATOR=';'
COMPOSE_FILE="docker-compose.yml"; for o in "${overlays[@]}"; do COMPOSE_FILE+=";$o"; done; export COMPOSE_FILE

modo3=base; modo4=base; resto=()
for o in "${overlays[@]}"; do
  case $o in
    *qs-3-bloqueo.yml)  modo3=bloqueo ;;
    *qs-4-replicas.yml) modo4=replicas ;;
    *)                  resto+=("$o") ;;
  esac
done
[[ $modo3 == bloqueo ]] && { python quality/qs-3/realm-bloqueo.py || exit 3; }
# Overlays que cada script recibe además de su propia táctica
con_3=("${resto[@]}"); [[ $modo4 == replicas ]] && con_3+=(deploy/overlays/qs-4-replicas.yml)
con_4=("${resto[@]}"); [[ $modo3 == bloqueo ]] && con_4+=(deploy/overlays/qs-3-bloqueo.yml)

mkdir -p results/regresion-cruzada
FECHA=$(date +%Y%m%d-%H%M%S)
TABLA="results/regresion-cruzada/$FECHA-$fila.txt"
echo "fila=$fila overlays=${overlays[*]:-ninguno}" > "$TABLA"
final=0

desplegar() { docker compose down -v >/dev/null 2>&1; docker compose up -d --wait >/dev/null 2>&1; }
anotar() {  # escenario exit carpeta
  local v; case $2 in 0) v=PASS ;; 1) v=FAIL ;; *) v=INCONCLUSO ;; esac
  echo "$1 | $v | $3" | tee -a "$TABLA"
  (( $2 > final )) && final=$2
}
correr() {  # escenario comando…: corre, guarda la salida y anota la carpeta que el script imprime
  local log; log=$(mktemp)
  "${@:2}" 2>&1 | tee "$log"; local rc=${PIPESTATUS[0]}
  anotar "$1" "$rc" "$(grep -oE 'Resultados: [^ ]+' "$log" | tail -1 | cut -d' ' -f2)"
  rm -f "$log"
}

for e in $ESCENARIOS; do
  echo "===== fila $fila: $e"
  case $e in
    qs-1|qs-2) correr "$e" bash quality/qs-1/correr.sh "$e" "cruzada-$fila" "${overlays[@]}" ;;
    qs-3) correr qs-3 bash quality/qs-3/correr.sh "$modo3" ataque "${con_3[@]}" ;;
    qs-4) correr qs-4 bash quality/qs-4/correr.sh "$modo4" qs-4-metricas "${con_4[@]}" ;;
    qs-5)
      out="results/qs-5/$(date +%Y%m%d-%H%M%S)-cruzada-$fila"
      if desplegar; then python quality/qs-5/integrar.py facturacion propio "$out"; anotar qs-5 $? "$out"
      else anotar qs-5 3 "no arrancó"; fi ;;
    qs-6)
      out="results/qs-6/$(date +%Y%m%d-%H%M%S)-cruzada-$fila"; mkdir -p "$out"
      if desplegar; then
        bash scripts/entorno.sh > "$out/entorno.txt"
        docker compose run --rm -T -e CAMPO=telefonoContacto -e COMO=atributo k6 run qs-6/campo-nuevo.js > "$out/k6.log" 2>&1
        case $? in 0) rc=0 ;; 99) rc=1 ;; *) rc=3 ;; esac   # 99 = k6: umbral no cumplido
        anotar qs-6 $rc "$out"
      else anotar qs-6 3 "no arrancó"; fi ;;
    suite)
      # verificar.js antes de la suite: comprueba la base y calienta (sin él, la primera petición de la suite pasó de 5 s)
      if desplegar && docker compose run --rm -T k6 run --quiet base/verificar.js >/dev/null 2>&1; then
        correr suite bash scripts/regresion.sh
      else anotar suite 3 "no arrancó o la base no es la esperada"; fi ;;
    *) echo "escenario desconocido: $e"; exit 2 ;;
  esac
done
docker compose down -v >/dev/null 2>&1
echo; cat "$TABLA"; exit $final
