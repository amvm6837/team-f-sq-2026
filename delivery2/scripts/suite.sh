#!/usr/bin/env bash
# Corre UNA suite del arnés de D2 dentro del contenedor `it` y deja la evidencia en
# results/<suite>/<corrida>[-<experimento>]/ (REQ-05/REQ-06; base del runner de REQ-11).
#
#   bash scripts/suite.sh <suite> [experimento]
#     suite:        etiqueta JUnit (@Tag): req05, s1, …
#     experimento:  E0.1, E1.2 … (opcional; "romper a propósito", ver it/.../support/Experiments.java)
#
# Qué hace:
#   1. mvn test -Dgroups=<suite>: los tests crean su entorno efímero (Testcontainers) y escriben
#      veredictos.txt (PASS/FAIL/ERROR por test), logs de Keycloak y lo observado.
#   2. Comprueba fuera de la JVM que no quedó ningún contenedor de Testcontainers (como SM-4).
#   3. Exit code: 0 solo si mvn pasó Y no quedaron contenedores. Sin `|| true`.
set -euo pipefail
export MSYS_NO_PATHCONV=1   # Git Bash: no reescribir rutas del contenedor

suite="${1:?uso: bash scripts/suite.sh <suite> [experimento]}"
exp="${2:-}"
cd "$(dirname "$0")/.."

run=$(date +%Y%m%d-%H%M%S)
dir="results/${suite}/${run}${exp:+-${exp}}"
mkdir -p "$dir"
out="${dir}/mvn.log"
label="org.testcontainers=true"

echo "== suite ${suite} corrida ${run} ${exp:+experimento ${exp}} → ${dir}" | tee "$out"
leftover=$(docker ps -aq --filter "label=${label}")
if [ -n "$leftover" ]; then
  echo "Hay contenedores de Testcontainers de otra corrida; se esperan 60 s a Ryuk" | tee -a "$out"
  for _ in $(seq 1 30); do [ -z "$(docker ps -aq --filter "label=${label}")" ] && break; sleep 2; done
fi

t0=$(date +%s)
set +e
# EXTRA_MVN: argumentos adicionales (p. ej. -Dcontract=… para los experimentos E2.x de S2).
docker compose run --rm it mvn -B test -Dgroups="${suite}" -Dsuite="${suite}" -Drun.id="${run}" \
  ${exp:+-Dexperiment="${exp}"} ${EXTRA_MVN:-} 2>&1 | tee -a "$out"
mvn_rc=${PIPESTATUS[0]}
set -e
t1=$(date +%s)

remaining=""
for _ in $(seq 1 30); do
  remaining=$(docker ps -a --filter "label=${label}" --format '{{.ID}} {{.Image}} {{.Status}}')
  [ -z "$remaining" ] && break
  sleep 2
done
clean_rc=0; [ -n "$remaining" ] && clean_rc=1
{
  echo "-- mvn exit=${mvn_rc}, duración $((t1 - t0)) s"
  if [ "$clean_rc" -ne 0 ]; then echo "LIMPIEZA FAIL: quedaron contenedores"; echo "$remaining"
  else echo "LIMPIEZA PASS: ningún contenedor con ${label}"; fi
  echo "-- veredictos (${dir}/veredictos.txt):"
  if [ -f "${dir}/veredictos.txt" ]; then cut -d' ' -f2- "${dir}/veredictos.txt"; else echo "(no se generó: ver mvn.log)"; fi
} | tee -a "$out" "${dir}/resumen.txt"

[ "$mvn_rc" -eq 0 ] && [ "$clean_rc" -eq 0 ]
