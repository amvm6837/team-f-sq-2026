#!/usr/bin/env bash
# REQ-08 · Driver de experimentos de inyección de fallas ("romper a propósito y observar", Lab 1).
#
#   bash delivery1/experiments/run-experiment.sh FX-4            # un experimento
#   bash delivery1/experiments/run-experiment.sh FX-1 FX-2 FX-3   # varios
#   bash delivery1/experiments/run-experiment.sh todos            # todos los FX-*.env (en orden numérico)
#   bash delivery1/experiments/run-experiment.sh restaurar        # recuperación tras una interrupción abrupta
#
# Cada experimento se define en delivery1/experiments/FX-n.env (variables de bash, ver README.md). El driver:
#   1. imprime la definición (componente, cambio exacto, tests que deben fallar);
#   2. aplica el cambio (parche de producción, SQL sobre la BD de prueba y/o parche de un test);
#   3. ejecuta el comando único de REQ-06 (run-tests.ps1 -Tier <tier>) o, en FX-9, también el runner antiguo;
#   4. compara los FAIL observados (results/latest/resumen.txt) con los esperados -> CONFIRMADO / NO CONFIRMADO;
#   5. SIEMPRE revierte (trap EXIT, aunque el experimento falle o se interrumpa) y verifica la reversión:
#      archivo de producción idéntico a HEAD, schema-check 25/25, test restaurado byte a byte.
# Salida: delivery1/results/experiments/FX-n.txt
set -uo pipefail
root=$(git rev-parse --show-toplevel)
D1="$root/delivery1"; EXP="$D1/experiments"; OUT="$D1/results/experiments"
mkdir -p "$OUT"
cd "$D1"

# Candado: dos lotes simultáneos se pisan (mutan el mismo archivo y leen el mismo results/latest).
LOCK="$OUT/.lock"
if [[ "${1:-}" != "restaurar" ]]; then
  mkdir "$LOCK" 2>/dev/null || { echo "Ya hay un lote de experimentos en curso ($LOCK). Si no es así, bórrelo y ejecute 'restaurar'."; exit 3; }
  trap 'rmdir "$LOCK" 2>/dev/null' EXIT
fi

psqlx() { docker compose exec -T kc-db psql -X -q -v ON_ERROR_STOP=1 -U keycloak -d keycloak -c "$1" 2>&1; }

run_one() (
  ID=""; TIPO=""; TIER=""; COMPONENTE=""; CAMBIO=""; DEBEN_FALLAR=""; ESPERA="FAIL"
  ARCHIVO=""; PARCHE=""; SQL_APLICAR=""; SQL_REVERTIR=""; TEST_ARCHIVO=""; TEST_PARCHE=""
  ANTES_DE_EJECUTAR=""; DESPUES_DE_REVERTIR=""
  # shellcheck disable=SC1090
  source "$EXP/$1.env"

  revertido=0; bak=""
  revert() {
    [[ $revertido == 1 ]] && return; revertido=1
    echo; echo "--- REVERSIÓN ($(date -Iseconds))"
    if [[ -n "$ARCHIVO" ]]; then
      git -C "$root" checkout -- "keycloak/$ARCHIVO"
      if git -C "$root" diff --quiet -- "keycloak/$ARCHIVO"; then echo "producción: keycloak/$ARCHIVO idéntico a HEAD"
      else echo "¡ATENCIÓN! keycloak/$ARCHIVO NO quedó idéntico a HEAD"; fi
    fi
    if [[ -n "$TEST_ARCHIVO" && -n "$bak" ]]; then
      cp "$bak" "$D1/$TEST_ARCHIVO"
      cmp -s "$bak" "$D1/$TEST_ARCHIVO" && echo "test: $TEST_ARCHIVO restaurado byte a byte" || echo "¡ATENCIÓN! $TEST_ARCHIVO no se restauró"
      rm -f "$bak"
    fi
    if [[ -n "$SQL_REVERTIR" ]]; then
      echo "SQL: $SQL_REVERTIR"; psqlx "$SQL_REVERTIR"
      docker compose run --rm schema-check 2>&1 | grep -E "SCHEMA-CHECK" | sed 's/^psql:[^ ]* //'
    fi
    if [[ -n "$DESPUES_DE_REVERTIR" ]]; then echo "post-reversión: $DESPUES_DE_REVERTIR"; eval "$DESPUES_DE_REVERTIR" 2>&1 | tail -3; fi
  }
  trap revert EXIT

  echo "=== $ID · $(date -Iseconds)"
  echo "Componente:    $COMPONENTE"
  echo "Cambio:        $CAMBIO"
  echo "Deben fallar:  ${DEBEN_FALLAR:-(ninguno: el experimento espera VERDE)}"
  echo "Tier/runner:   $TIER"
  echo
  echo "--- APLICACIÓN"
  if [[ -n "$ARCHIVO" ]]; then
    git -C "$root" diff --quiet -- "keycloak/$ARCHIVO" || { echo "ABORTA: keycloak/$ARCHIVO tiene cambios previos"; exit 2; }
    python -I "$D1/scripts/aplicar-parche.py" "$root/keycloak/$ARCHIVO" "$EXP/$PARCHE" || exit 2
    git -C "$root" --no-pager diff -U1 -- "keycloak/$ARCHIVO" | sed 's/\r$//' | grep -vE '^(diff --git|index )'
  fi
  if [[ -n "$TEST_ARCHIVO" ]]; then
    bak=$(mktemp); cp "$D1/$TEST_ARCHIVO" "$bak"
    python -I "$D1/scripts/aplicar-parche.py" "$D1/$TEST_ARCHIVO" "$EXP/$TEST_PARCHE" || exit 2
    diff -U1 "$bak" "$D1/$TEST_ARCHIVO" | tail -n +3
  fi
  if [[ -n "$SQL_APLICAR" ]]; then echo "SQL: $SQL_APLICAR"; psqlx "$SQL_APLICAR" || exit 2; fi
  if [[ -n "$ANTES_DE_EJECUTAR" ]]; then echo "pre-ejecución: $ANTES_DE_EJECUTAR"; eval "$ANTES_DE_EJECUTAR" 2>&1 | tail -3; fi

  if [[ "$TIPO" == "runner-antiguo" ]]; then
    echo; echo "--- EJECUCIÓN 1: runner ANTIGUO (tests/run-all-tests.sh de la entrega original, extraído de git HEAD)"
    old=$(mktemp -d); mkdir -p "$old/tests/sql" "$old/results"
    git -C "$root" show HEAD:delivery1/tests/run-all-tests.sh > "$old/tests/run-all-tests.sh"
    git -C "$root" show HEAD:delivery1/tests/sql/run-sql-tests.sh > "$old/tests/sql/run-sql-tests.sh"
    for f in organization-entity-test.sql organization-domain-test.sql; do git -C "$root" show HEAD:delivery1/tests/sql/$f > "$old/tests/sql/$f"; done
    chmod +x "$old/tests/run-all-tests.sh" "$old/tests/sql/run-sql-tests.sh"
    t0=$(date +%s); bash "$old/tests/run-all-tests.sh" > "$old/salida.txt" 2>&1; rcold=$?
    grep -E "^Tier:|TIER VERDICT|Tiers passed|Tiers failed|echo|compiled" "$old/salida.txt"
    echo "# exit code del runner antiguo: $rcold  ($(( $(date +%s) - t0 )) s)"
    old_logic=$(grep -c "TIER VERDICT: Logic (JUnit 5) -> PASS" "$old/salida.txt"); rm -rf "$old"
  fi

  echo; echo "--- EJECUCIÓN${TIPO:+ 2}: runner nuevo · pwsh run-tests.ps1 -Tier $TIER"
  antes=$(head -1 "$D1/results/latest/resumen.txt" 2>/dev/null | grep -oE '[0-9]{8}-[0-9]{6}')
  t0=$(date +%s)
  pwsh -NoProfile -File "$D1/run-tests.ps1" -Tier "$TIER" > /dev/null 2>&1; rc=$?
  dur=$(( $(date +%s) - t0 ))
  grep -E "^(===|FAIL|ERROR)" "$D1/results/latest/resumen.txt"
  echo "# exit code del runner: $rc  ($dur s) · corrida: $(head -1 "$D1/results/latest/resumen.txt" | grep -oE '[0-9]{8}-[0-9]{6}')"

  despues=$(head -1 "$D1/results/latest/resumen.txt" | grep -oE '[0-9]{8}-[0-9]{6}')
  # Un test en rojo es FAIL (falla el oráculo) o ERROR (excepción inesperada, p. ej. NPE), como en el Lab 1.
  observados=$(grep -E '^(FAIL|ERROR) ' "$D1/results/latest/resumen.txt" | awk '{print $2}' | grep -v SIN-ID | sort -u | paste -sd' ' -)
  echo; echo "--- VEREDICTO"
  echo "Rojo observado (FAIL o ERROR): ${observados:-ninguno}"
  ok=1
  if [[ "$antes" == "$despues" ]]; then ok=0; echo "ERROR: el runner no produjo una corrida nueva (results/latest sigue en $antes)"; fi
  if [[ "$ESPERA" == "VERDE" ]]; then
    [[ $rc -eq 0 ]] || ok=0
    echo "Esperado: el runner termina en VERDE (exit 0) aunque la restricción no existe"
  else
    [[ $rc -ne 0 ]] || ok=0
    for e in $DEBEN_FALLAR; do [[ " $observados " == *" $e "* ]] || { ok=0; echo "falta en FAIL: $e"; }; done
  fi
  if [[ "$TIPO" == "runner-antiguo" ]]; then
    [[ "$old_logic" -ge 1 ]] || ok=0
    echo "Runner antiguo, tier Logic: $([[ "$old_logic" -ge 1 ]] && echo 'PASS (con la falla aplicada)' || echo 'no PASS')"
  fi
  [[ $ok == 1 ]] && echo "VEREDICTO DEL EXPERIMENTO: CONFIRMADO" || echo "VEREDICTO DEL EXPERIMENTO: NO CONFIRMADO"
)

if [[ "${1:-}" == "restaurar" ]]; then
  # Recuperación si un experimento se interrumpió de forma abrupta (p. ej. SIGKILL: ningún trap se ejecuta).
  for e in "$EXP"/FX-*.env; do a=$(grep -oP '^ARCHIVO="\K[^"]+' "$e"); [[ -n "$a" ]] && git -C "$root" checkout -- "keycloak/$a"; done
  docker ps -q --filter "name=team-f-delivery1-java-tests-run" --filter "name=team-f-delivery1-ui-tests-run" | xargs -r docker rm -f >/dev/null
  echo "producción: [$(git -C "$root" status --porcelain keycloak/services/src/main keycloak/server-spi/src/main keycloak/js/apps/admin-ui/src/organizations/DetailOrganization.tsx keycloak/js/apps/admin-ui/src/organizations/DetailOraganzationHeader.tsx)] (vacío = HEAD)"
  docker compose run --rm schema-check 2>&1 | grep -E "SCHEMA-CHECK"
  echo "Si se interrumpió FX-13, reinstale server-spi: docker compose run --rm java-tests mvn -o -q -pl server-spi install -DskipTests"
  exit 0
fi
if [[ "${1:-}" == "todos" ]]; then
  # (la ruta del repo tiene espacios: nada de ls | xargs)
  set -- $(for f in "$EXP"/FX-*.env; do b=${f##*/}; echo "${b%.env}"; done | sort -t- -k2 -n)
fi
for fx in "$@"; do [[ -f "$EXP/$fx.env" ]] || { echo "No existe la definición $EXP/$fx.env"; exit 2; }; done
for fx in "$@"; do
  echo ">> $fx"
  run_one "$fx" > "$OUT/$fx.txt" 2>&1
  grep -E "VEREDICTO DEL EXPERIMENTO|ATENCIÓN|ABORTA" "$OUT/$fx.txt" | sed "s/^/   /"
done
echo "producción tras los experimentos: [$(git -C "$root" status --porcelain keycloak/services/src/main keycloak/server-spi-private/src/main keycloak/js/apps/admin-ui/src/organizations/DetailOrganization.tsx)] (vacío = intacto)"
