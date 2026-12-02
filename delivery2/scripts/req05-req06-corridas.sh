#!/usr/bin/env bash
# Batería de corridas de REQ-05 y REQ-06 (evidencia de los criterios de aceptación):
#   - repetibilidad: req05 y s1 dos veces con el sistema intacto;
#   - experimentos "romper a propósito": E0.1 (req05 y s1) y E1.2…E1.9 (s1).
# Cada corrida deja su carpeta en results/<suite>/<corrida>[-<experimento>]/. Un exit distinto de 0
# en un experimento es lo ESPERADO (el experimento pone tests en rojo); el resumen lo registra.
#
#   bash scripts/req05-req06-corridas.sh
set -uo pipefail
cd "$(dirname "$0")/.."
log=results/req05-req06-corridas.txt
echo "== corridas REQ-05/REQ-06 $(date -Iseconds)" | tee -a "$log"
run() {
  bash scripts/suite.sh "$@" > /dev/null 2>&1
  rc=$?
  d=$(ls -d results/"$1"/2* | tail -1)
  echo "$(date -Iseconds) suite=$1 experimento=${2:-ninguno} exit=$rc carpeta=$d $(grep -c '^' "$d/veredictos.txt" 2>/dev/null) veredictos: $(cut -d' ' -f2 "$d/veredictos.txt" 2>/dev/null | sort | uniq -c | tr '\n' ' ')" | tee -a "$log"
}
run req05
run s1
for e in E0.1; do run req05 "$e"; done
for e in E0.1 E1.2 E1.3 E1.4 E1.5 E1.6 E1.7 E1.8 E1.9; do run s1 "$e"; done
echo "== fin $(date -Iseconds)" | tee -a "$log"
