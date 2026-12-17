#!/usr/bin/env bash
# Táctica de QS-4: despliega un cambio sin cortar el servicio (rolling upgrade, "primero entra, luego sale").
#   bash quality/qs-4/desplegar-progresivo.sh deploy/overlays/<cambio>.yml [overlays de otras tácticas]
# Por cada instancia vieja: arranca una nueva con el cambio, espera a que esté sana y retira la vieja.
set -euo pipefail
cd "$(dirname "$0")/../.."
cambio=${1:?uso: desplegar-progresivo.sh <overlay con el cambio>}
antes=(docker compose -f docker-compose.yml -f deploy/overlays/qs-4-replicas.yml)
for overlay in "${@:2}"; do antes+=(-f "$overlay"); done
nuevo=("${antes[@]}" -f "$cambio")

# 1. ¿Keycloak admite que convivan la configuración vieja y la nueva? exit 0 = sí (update-compatibility.adoc)
kc() { MSYS_NO_PATHCONV=1 "$@" run --rm -T --no-deps --workdir /opt/keycloak --entrypoint bash keycloak -c "$guion"; }
opciones="--http-enabled=true --hostname-strict=false --proxy-headers=xforwarded --health-enabled=true"
guion="bin/kc.sh update-compatibility metadata --file=/tmp/m.json $opciones >&2 && cat /tmp/m.json"
metadatos=$(kc "${antes[@]}" 2>/dev/null | base64 -w0)
guion="echo $metadatos | base64 -d > /tmp/m.json && bin/kc.sh update-compatibility check --file=/tmp/m.json $opciones"
kc "${nuevo[@]}" || { echo "El cambio no admite despliegue progresivo: no se toca nada." >&2; exit 2; }

# 2. Reemplazo de a una
viejas=$("${antes[@]}" ps -q keycloak)
n=$(wc -w <<< "$viejas")
for vieja in $viejas; do
  "${nuevo[@]}" up -d --wait --no-recreate --scale keycloak=$((n + 1))
  docker stop "$vieja" && docker rm "$vieja"
done
"${nuevo[@]}" up -d --wait --no-recreate --scale keycloak="$n"
