#!/usr/bin/env bash
# QS-2, búsqueda del límite: una corrida por población, cada una con datos reiniciados.
#   bash quality/qs-1/knee-point.sh base
#   bash quality/qs-1/knee-point.sh cpu4 deploy/overlays/qs-2-cpu4.yml
# No da veredicto (lo dan las 3 corridas de correr.sh): deja la tabla en results/qs-2/knee-point-<etiqueta>.txt.
set -uo pipefail
cd "$(dirname "$0")/../.."
etiqueta=${1:?nombre}
shift
tabla="results/qs-2/knee-point-$etiqueta.txt"
mkdir -p results/qs-2
echo "usuarios | p95 ms | errores % | peticiones/s | logins/s | CPU media Keycloak | CPU media k6 | carpeta" > "$tabla"
for usuarios in ${POBLACIONES:-20 50 100 200 400}; do
  VUS=$usuarios REPETICIONES=1 bash quality/qs-1/correr.sh qs-2 "knee-point-$etiqueta-$usuarios" "$@"
  [[ $? == 3 ]] && { echo "$usuarios | INCONCLUSO" >> "$tabla"; continue; }
  carpeta=$(ls -d results/qs-2/*-"knee-point-$etiqueta-$usuarios" | tail -1)
  awk -v usuarios="$usuarios" -v carpeta="$carpeta" '
    /^p95_ms=/            { split($1, campo, "="); p95 = campo[2] }
    /^errores_servidor=/  { split($1, campo, "="); errores = campo[2] }
    /^peticiones=/        { gsub(/[()]|\/s,/, " "); porSegundo = $2; split($NF, campo, "="); logins = campo[2] }
    /keycloak-1: CPU/     { keycloak = $4 " %" }
    /-k6: CPU/            { generador = $4 " %" }
    END { print usuarios " | " p95 " | " errores " | " porSegundo " | " logins " | " keycloak " | " generador " | " carpeta }
  ' "$carpeta/1/resumen.txt" >> "$tabla"
done
cat "$tabla"
