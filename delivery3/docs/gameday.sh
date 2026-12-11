#!/usr/bin/env bash
# GAMEDAY — Delivery 3 · Equipo F · Keycloak Organizations
#
# Ensayo guiado de la suite de sistema: se despliega, se toma la línea base, se rompe el sistema a
# propósito (experimentos E#.#), se comprueba que la suite reacciona COMO SE PREDIJO y se verifica que
# todo quedó revertido. Al final imprime un marcador: ronda -> esperado -> observado -> OK/DESVIACIÓN.
#
#   bash docs/gameday.sh                 # gameday completo (≈ 8-12 min), sin E1.2
#   bash docs/gameday.sh --con-e12       # incluye E1.2 (construye una imagen mutada; necesita ../keycloak)
#   bash docs/gameday.sh --rapido        # solo despliegue + línea base + E1.1 (≈ 3 min)
#   bash docs/gameday.sh --limpio        # antes de empezar: docker compose down -v (estado inicial)
#   bash docs/gameday.sh --pausa         # se detiene antes de cada ronda (para presentarlo en vivo)
#
# Exit: 0 todas las rondas como se predijo · 1 alguna desviación · 2 falta un prerrequisito.
# Todo se ejecuta con los scripts del proyecto (run-system-tests.sh, experimento.sh); este archivo solo
# orquesta y compara contra lo esperado. Las corridas quedan en results/ como cualquier otra.
set -uo pipefail
cd "$(dirname "$0")/.."

CON_E12=0; RAPIDO=0; LIMPIO=0; PAUSA=0
for arg in "$@"; do
  case "$arg" in
    --con-e12) CON_E12=1 ;;
    --rapido)  RAPIDO=1 ;;
    --limpio)  LIMPIO=1 ;;
    --pausa)   PAUSA=1 ;;
    *) echo "opción desconocida: $arg"; exit 2 ;;
  esac
done

KC_IMAGE_BASE=team-f/keycloak:999.0.0-SNAPSHOT-d22c7c58
TOTAL=57                     # 51 casos de API (T##) + 6 escenarios de UI (U#)
BASE_FAILS="T24"             # H-1: dominio de 11 partes aceptado (defecto real, FR-06)
SCORE=()                     # "ronda|esperado|observado|veredicto"
DESVIACIONES=0
T0=$(date +%s)

# --- utilidades -------------------------------------------------------------------------------------
titulo() { echo; echo "=================================================================================="; echo "  $*"; echo "=================================================================================="; }
pausa()  { [[ $PAUSA -eq 1 ]] && read -r -p "  [Enter] para continuar con: $* " _ || true; }
ultima() { ls -d results/*-"$1" 2>/dev/null | sort | tail -1; }                    # carpeta más reciente con etiqueta
fails()  { awk '$1=="FAIL"{print $2}' "$1/veredictos.txt" 2>/dev/null | sort | xargs; }
cuenta() { awk -v v="$2" '$1==v{n++} END{print n+0}' "$1/veredictos.txt" 2>/dev/null || echo 0; }
resumen(){ echo "PASS=$(cuenta "$1" PASS) FAIL=$(cuenta "$1" FAIL) INC=$(cuenta "$1" INCONCLUSO) fails=[$(fails "$1")]"; }

anotar() {   # anotar <ronda> <esperado> <observado> <ok:0|1>
  local v="OK"; [[ $4 -eq 1 ]] || { v="DESVIACIÓN"; DESVIACIONES=$((DESVIACIONES+1)); }
  SCORE+=("$1|$2|$3|$v")
  echo; echo "  >> $1: $v"; echo "     esperado:  $2"; echo "     observado: $3"
}

esperar_fails() {   # esperar_fails <ronda> <etiqueta> <fails esperados> <exit esperado> <exit real>
  local dir; dir=$(ultima "$2")
  if [[ -z "$dir" || ! -f "$dir/veredictos.txt" ]]; then anotar "$1" "fails=[$3] exit=$4" "sin carpeta de resultados" 0; return; fi
  local obs; obs=$(fails "$dir")
  local ok=0; [[ "$obs" == "$3" && "$5" == "$4" ]] && ok=1
  anotar "$1" "fails=[$3] exit=$4" "$(resumen "$dir") exit=$5  ($dir)" $ok
}

# --- Ronda 0: prerrequisitos ----------------------------------------------------------------------
titulo "RONDA 0 · Prerrequisitos"
docker info >/dev/null 2>&1 || { echo "Docker Desktop no está encendido."; exit 2; }
docker image inspect "$KC_IMAGE_BASE" >/dev/null 2>&1 || { echo "Falta la imagen $KC_IMAGE_BASE (REQ-00, ../delivery2)."; exit 2; }
if [[ $CON_E12 -eq 1 && ! -f ../keycloak/services/src/main/java/org/keycloak/organization/utils/Organizations.java ]]; then
  echo "E1.2 necesita la copia local ../keycloak."; exit 2
fi
echo "  Docker OK · imagen bajo prueba OK · E1.2=$CON_E12 · rápido=$RAPIDO · limpio=$LIMPIO"

# --- Ronda 1: despliegue con un comando --------------------------------------------------------------
titulo "RONDA 1 · Despliegue con un comando (REQ-01)"
pausa "despliegue"
[[ $LIMPIO -eq 1 ]] && docker compose down -v
t=$(date +%s)
docker compose up -d --wait; rc=$?
anotar "R1 despliegue" "exit=0 (keycloak sano = GET /realms/team-f -> 200)" "exit=$rc en $(( $(date +%s)-t )) s" $([[ $rc -eq 0 ]] && echo 1 || echo 0)
[[ $rc -eq 0 ]] || { echo "Sin despliegue no hay gameday."; exit 1; }

# --- Ronda 2: línea base ---------------------------------------------------------------------------
titulo "RONDA 2 · Línea base: suite completa (API + UI)"
echo "  Hipótesis: 56 PASS y 1 FAIL (T24 = hallazgo H-1). El FAIL es un defecto REAL, no un test roto."
pausa "línea base"
bash scripts/run-system-tests.sh --label gameday-base; rc=$?
esperar_fails "R2 línea base" gameday-base "$BASE_FAILS" 1 $rc

# --- Ronda 3: E1.1 inconcluso no es fallo ----------------------------------------------------------
titulo "RONDA 3 · E1.1 · Se cae el punto de entrada"
echo "  Hipótesis: 57 INCONCLUSO, 0 FAIL, exit 3. El criterio de entrada (conftest.py) evita 57 falsos defectos."
pausa "E1.1"
bash scripts/experimento.sh E1.1; rc=$?
dir=$(ultima E1.1)
inc=$(cuenta "$dir" INCONCLUSO)
anotar "R3 E1.1" "INC=$TOTAL FAIL=0 exit=3" "$(resumen "$dir") exit=$rc" $([[ $inc -eq $TOTAL && $rc -eq 3 ]] && echo 1 || echo 0)

if [[ $RAPIDO -eq 0 ]]; then
  # --- Ronda 4: E2.1 defecto que solo ve la UI ----------------------------------------------------
  titulo "RONDA 4 · E2.1 · account-console sin redirect URIs"
  echo "  Hipótesis: los 51 casos de API no cambian; fallan U3 y U4 (la persona no termina en su cuenta)."
  pausa "E2.1"
  bash scripts/experimento.sh E2.1; rc=$?
  esperar_fails "R4 E2.1" E2.1 "T24 U3 U4" 1 $rc

  # --- Ronda 5: E1.3 entorno distinto de producción ------------------------------------------------
  titulo "RONDA 5 · E1.3 · frontendUrl de 'producción'"
  echo "  Hipótesis: fallan U3-U6 (enlaces y redirecciones apuntan a localhost:18080, que el runner no alcanza)."
  echo "             Son fallas del ENTORNO, no del sistema."
  pausa "E1.3"
  bash scripts/experimento.sh E1.3; rc=$?
  esperar_fails "R5 E1.3" E1.3 "T24 U3 U4 U5 U6" 1 $rc

  # --- Ronda 6: E2.3 lo que la especificación no fija ----------------------------------------------
  titulo "RONDA 6 · E2.3 · Vigencia de invitaciones 12 h -> 10 min"
  echo "  Hipótesis: NADA cambia (ningún FR fija la vigencia). Es pregunta de aceptación, no de verificación."
  pausa "E2.3"
  bash scripts/experimento.sh E2.3; rc=$?
  esperar_fails "R6 E2.3" E2.3 "$BASE_FAILS" 1 $rc

  # --- Ronda 7: E2.2 esperas -----------------------------------------------------------------------
  titulo "RONDA 7 · E2.2 · Esperar condiciones, no tiempos (solo UI)"
  echo "  Hipótesis a) sin espera: resultado NO determinista (U3/U4 pueden fallar) -> informativo."
  echo "  Hipótesis b) sleep 1 s: 6/6 PASS pero más lento que la espera por condición."
  pausa "E2.2a y E2.2b"
  bash scripts/experimento.sh E2.2a; rc=$?
  dir=$(ultima E2.2a)
  anotar "R7a E2.2a (informativa)" "cualquier resultado; se registra la carrera" "$(resumen "$dir") exit=$rc" 1
  t=$(date +%s)
  bash scripts/experimento.sh E2.2b; rc=$?
  dir=$(ultima E2.2b)
  anotar "R7b E2.2b" "6 PASS, 0 FAIL" "$(resumen "$dir") en $(( $(date +%s)-t )) s" \
    $([[ $(cuenta "$dir" PASS) -eq 6 && $(cuenta "$dir" FAIL) -eq 0 ]] && echo 1 || echo 0)

  # --- Ronda 8 (opcional): E1.2 versión nueva con un defecto ---------------------------------------
  if [[ $CON_E12 -eq 1 ]]; then
    titulo "RONDA 8 · E1.2 · Mutación '<' -> '<=' en Organizations.java"
    echo "  Hipótesis: solo T19 (valor límite: comodín con 2 partes) pasa a FAIL; la UI no lo ve."
    pausa "E1.2"
    bash scripts/experimento.sh E1.2; rc=$?
    esperar_fails "R8 E1.2" E1.2 "T19 T24" 1 $rc
  fi
fi

# --- Ronda 9: ¿quedó todo revertido? -----------------------------------------------------------------
titulo "RONDA 9 · Verificación de reversión"
echo "  Hipótesis: la suite vuelve a dar exactamente la línea base (solo T24)."
pausa "verificación"
bash scripts/run-system-tests.sh --label gameday-final; rc=$?
esperar_fails "R9 reversión" gameday-final "$BASE_FAILS" 1 $rc

# --- Marcador -----------------------------------------------------------------------------------------
titulo "MARCADOR DEL GAMEDAY  ($(( ($(date +%s)-T0)/60 )) min)"
printf "  %-24s %-12s %s\n" "RONDA" "VEREDICTO" "OBSERVADO"
for row in "${SCORE[@]}"; do
  IFS='|' read -r r e o v <<<"$row"
  printf "  %-24s %-12s %s\n" "$r" "$v" "$o"
done
echo
if [[ $DESVIACIONES -eq 0 ]]; then
  echo "  Todas las rondas se comportaron como se predijo."
else
  echo "  $DESVIACIONES ronda(s) con DESVIACIÓN: revisar results/<carpeta>/veredictos.txt y pytest.log."
fi
echo "  Para volver al estado inicial: docker compose down -v"
[[ $DESVIACIONES -eq 0 ]]
