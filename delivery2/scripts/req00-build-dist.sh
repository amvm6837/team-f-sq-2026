#!/usr/bin/env bash
# REQ-00 · Lanza el build de la distribución (servicio kc-dist) y lo vigila desde el host.
#   bash scripts/req00-build-dist.sh [--fresh]
# Corta el build (docker stop) si:
#   - pasa de LIMIT_S segundos (por defecto 3600 = 1 h), o
#   - el disco libre baja de MIN_FREE_GB (por defecto 20 GB) en la VM de Docker (donde viven los
#     volúmenes) o en las unidades C: / D: del host.
# Salidas: results/req-00/build-dist.log (log completo) y results/req-00/build-dist-monitor.tsv.
set -uo pipefail
export MSYS_NO_PATHCONV=1
cd "$(dirname "$0")/.."

LIMIT_S=${LIMIT_S:-3600}
MIN_FREE_GB=${MIN_FREE_GB:-20}
NAME=d2-kc-dist
mkdir -p results/req-00
LOG=results/req-00/build-dist.log
MON=results/req-00/build-dist-monitor.tsv

docker rm -f "$NAME" >/dev/null 2>&1 || true

# Manifiesto del árbol keycloak/ tal como está en git (fin de línea LF, como upstream). La copia
# de Windows tiene CRLF por core.autocrlf=true; build-dist.sh devuelve a LF los archivos de texto
# y verifica cada archivo contra su hash de blob. Se generan aquí porque el contenedor no tiene git.
git -C .. -c core.quotepath=off ls-files -s -- keycloak | sed 's#\tkeycloak/#\t#' > docker/kc-dist/manifest.lst
git -C .. -c core.quotepath=off ls-files --eol -- keycloak | awk '$1=="i/lf"' | sed 's#^.*\tkeycloak/##' > docker/kc-dist/text-lf.lst
git -C .. rev-parse HEAD > docker/kc-dist/team-commit.txt
echo "manifiesto: $(wc -l < docker/kc-dist/manifest.lst) archivos, texto LF: $(wc -l < docker/kc-dist/text-lf.lst), commit equipo $(cat docker/kc-dist/team-commit.txt)"
echo -e "fecha\tseg\tmem_contenedor\tcpu\tlibre_vm_GB\tlibre_C_GB\tlibre_D_GB" > "$MON"

T0=$(date +%s)
docker compose --profile build run --rm --name "$NAME" kc-dist "$@" > "$LOG" 2>&1 &
PID=$!

free_gb_host() { df -BG "$1" 2>/dev/null | awk 'NR==2{gsub("G","",$4); print $4}'; }
reason=""
peak_mem=""
while kill -0 "$PID" 2>/dev/null; do
  sleep 30
  now=$(date +%s); el=$((now - T0))
  stats=$(docker stats --no-stream --format '{{.MemUsage}}\t{{.CPUPerc}}' "$NAME" 2>/dev/null | head -1)
  vm=$(docker exec "$NAME" df -BG /build 2>/dev/null | awk 'NR==2{gsub("G","",$4); print $4}')
  c=$(free_gb_host /c); d=$(free_gb_host /d)
  echo -e "$(date -Is)\t${el}\t${stats:-?\t?}\t${vm:-?}\t${c:-?}\t${d:-?}" >> "$MON"
  for v in "$vm" "$c" "$d"; do
    if [[ -n "$v" && "$v" =~ ^[0-9]+$ && "$v" -lt "$MIN_FREE_GB" ]]; then reason="disco libre ${v} GB < ${MIN_FREE_GB} GB"; fi
  done
  if (( el > LIMIT_S )); then reason="tiempo ${el} s > ${LIMIT_S} s"; fi
  if [[ -n "$reason" ]]; then
    echo "### $(date -Is) CORTE DEL MONITOR: $reason" | tee -a "$LOG"
    docker stop -t 20 "$NAME" >/dev/null 2>&1
    break
  fi
done
wait "$PID"; rc=$?
T1=$(date +%s)
echo "### $(date -Is) kc-dist exit=$rc duracion_total=$((T1 - T0)) s${reason:+ corte=\"$reason\"}" | tee -a "$LOG"
[[ -z "$reason" ]] && exit "$rc" || exit 10
