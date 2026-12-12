#!/usr/bin/env bash
# Corre la suite funcional de D3 contra el sistema ya desplegado y la compara con su referencia:
# 56 PASS y 1 FAIL conocido (T24). Los filtros de pytest se pasan tal cual (entonces no se compara).
#   bash scripts/regresion.sh [filtros de pytest]
# Exit: 0 igual a la referencia · 1 distinta · 3 INCONCLUSO (el sistema no respondió).
set -uo pipefail
cd "$(dirname "$0")/.."
export RUN_ID="$(date +%Y%m%d-%H%M%S)"
OUT="results/regresion/$RUN_ID"
mkdir -p "$OUT"
bash scripts/entorno.sh > "$OUT/entorno.txt" || exit 3

docker compose run --rm -T regresion -v -rs "$@" 2>&1 | tee "$OUT/pytest.log"
rc=${PIPESTATUS[0]}
echo "Resultados: $OUT"
grep -q '^INCONCLUSO' "$OUT/veredictos.txt" 2>/dev/null && { echo "INCONCLUSO"; exit 3; }
[[ $# -gt 0 ]] && exit "$rc"

pass=$(grep -c '^PASS' "$OUT/veredictos.txt")
fallan=$(awk '$1=="FAIL"{print $2}' "$OUT/veredictos.txt" | sort | xargs)
if [[ "$pass" == 56 && "$fallan" == T24 ]]; then
  echo "REGRESION: PASS (igual a la referencia de D3: 56 PASS, FAIL T24)"
else
  echo "REGRESION: FAIL ($pass PASS; fallan: ${fallan:-ninguno}; se esperaba 56 PASS y FAIL T24)"; exit 1
fi
