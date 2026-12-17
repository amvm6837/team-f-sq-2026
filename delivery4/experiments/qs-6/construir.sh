#!/usr/bin/env bash
# Construye la imagen de un ensayo de QS-6 a partir de su parche, sin tocar ../keycloak:
#   bash experiments/qs-6/construir.sh ensayo-1     ->  team-f/keycloak:qs-6-ensayo-1
#   KC_IMAGE=team-f/keycloak:qs-6-ensayo-1 docker compose up -d --wait
set -euo pipefail
cd "$(dirname "$0")"
ensayo=${1:?uso: construir.sh <carpeta del ensayo>}
parche="$PWD/$ensayo/cambio.patch"
ctx=$(mktemp -d); trap 'rm -rf "$ctx"' EXIT
mkdir "$ctx/fuentes"
# Copia solo los archivos que el parche modifica (los nuevos los crea el propio parche)
for f in $(sed -nE 's#^--- a/([^\t]*).*#\1#p' "$parche"); do
  mkdir -p "$ctx/fuentes/$(dirname "$f")"; cp "../../../keycloak/$f" "$ctx/fuentes/$f"
done
(cd "$ctx/fuentes" && git init -q . && git apply --ignore-whitespace "$parche" && rm -rf .git)
cp Dockerfile empaquetar.sh "$ctx/"
docker build -t "team-f/keycloak:qs-6-$ensayo" "$(cygpath -m "$ctx" 2>/dev/null || echo "$ctx")"
