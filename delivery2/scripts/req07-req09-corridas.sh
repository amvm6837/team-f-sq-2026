#!/usr/bin/env bash
# Batería de corridas de REQ-07 (S3), REQ-08 (S4) y REQ-09 (S2):
#   - repetibilidad: s3, s4, s2 (proveedor) y s2-consumidor una 2.ª vez con el sistema intacto;
#   - experimentos: E3.1–E3.3, E4.1–E4.2, E2.1–E2.3 (ambos lados donde aplica).
# Un exit distinto de 0 en un experimento es lo ESPERADO; el resumen lo registra.
#
#   bash scripts/req07-req09-corridas.sh
set -uo pipefail
cd "$(dirname "$0")/.."
log=results/req07-req09-corridas.txt
echo "== corridas REQ-07/08/09 $(date -Iseconds)" | tee -a "$log"
summary() { # $1 suite-dir  $2 etiqueta  $3 rc
  d=$(ls -d results/"$1"/2* | tail -1)
  echo "$(date -Iseconds) $2 exit=$3 carpeta=$d veredictos: $(grep -oE '^([^ ]+ )?(PASS|FAIL|ERROR|SKIP)' "$d/veredictos.txt" 2>/dev/null | grep -oE '(PASS|FAIL|ERROR|SKIP)$' | sort | uniq -c | tr '\n' ' ')" | tee -a "$log"
}
suite() { EXTRA_MVN="${3:-}" bash scripts/suite.sh "$1" "${2:-}" > /dev/null 2>&1; summary "$1" "suite=$1 experimento=${2:-ninguno}" $?; }
consumer() { bash scripts/s2-consumidor.sh "$@" > /dev/null 2>&1; summary s2-consumidor "s2-consumidor experimento=${1:-ninguno}" $?; }

# repetibilidad
suite s3; suite s4; suite s2; consumer
# S3
for e in E3.1 E3.2 E3.3; do suite s3 "$e"; done
# S4
for e in E4.1 E4.2; do suite s4 "$e"; done
# S2: contratos mutados en ambos lados; E2.3 solo consumidor (cambia el cliente)
for e in E2.1 E2.2; do
  f="results/s2-experimentos/contrato-${e}.json"
  python scripts/s2-mutar-contrato.py "$e" "$f" | tee -a "$log"
  suite s2 "$e" "-Dcontract=/workspace/delivery2/${f}"
  consumer "$e" "$f"
done
consumer E2.3
echo "== fin $(date -Iseconds)" | tee -a "$log"
