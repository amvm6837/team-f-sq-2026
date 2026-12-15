#!/usr/bin/env bash
# Huella reproducible de la versión bajo prueba (REQ-00).
#
# Uso (desde la raíz del repo team-f-sq-2026, en Git Bash o Linux):
#   bash delivery1/scripts/huella-fuentes.sh                 # huella de la copia local
#   bash delivery1/scripts/huella-fuentes.sh <clon-upstream>  # además busca el commit upstream equivalente
#
# La huella es el hash de árbol git (SHA-1) de cada directorio. Se calcula sobre el
# contenido versionado (blobs normalizados a LF), así que NO depende de core.autocrlf
# ni del sistema operativo: dos copias con los mismos archivos dan el mismo hash, y
# ese hash es directamente comparable con el del repositorio github.com/keycloak/keycloak.
set -euo pipefail

MODULES=(
  "services/src/main"
  "model/jpa/src/main"
  "js/apps/admin-ui/src"
)

root=$(git rev-parse --show-toplevel)
cd "$root"

echo "fecha_calculo: $(date -Iseconds)"
echo "repo_equipo_commit: $(git rev-parse HEAD)"
echo "version_pom_raiz: $(grep -m1 -oP '(?<=<version>)[^<]+' keycloak/pom.xml)"

dirty=$(git status --porcelain -- keycloak/services/src/main keycloak/model/jpa/src/main keycloak/js/apps/admin-ui/src | wc -l)
echo "cambios_sin_commit_en_modulos: ${dirty}"

for m in "${MODULES[@]}"; do
  printf 'tree %-24s %s\n' "$m" "$(git rev-parse "HEAD:keycloak/$m")"
done
printf 'tree %-24s %s\n' "(keycloak/ completo)" "$(git rev-parse HEAD:keycloak)"

agg=$(for m in "${MODULES[@]}"; do git rev-parse "HEAD:keycloak/$m"; done | sha256sum | cut -d' ' -f1)
echo "huella_agregada_sha256: ${agg}"

# Búsqueda opcional del commit upstream cuyos tres árboles coinciden.
if [[ $# -ge 1 ]]; then
  up="$1"
  echo "buscando commit upstream equivalente en: $up"
  want=(); for m in "${MODULES[@]}"; do want+=("$(git rev-parse "HEAD:keycloak/$m")"); done
  git -C "$up" rev-list HEAD | while read -r c; do
    ok=1
    for i in "${!MODULES[@]}"; do
      got=$(git -C "$up" rev-parse -q --verify "$c:${MODULES[$i]}" 2>/dev/null || true)
      [[ "$got" == "${want[$i]}" ]] || { ok=0; break; }
    done
    [[ $ok == 1 ]] && echo "commit_upstream_equivalente: $c $(git -C "$up" log -1 --format='%ci %an | %s' "$c")"
  done
fi
