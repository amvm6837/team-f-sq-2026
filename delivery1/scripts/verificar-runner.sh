#!/usr/bin/env bash
# REQ-06 · Verifica que el comando único (run-tests.ps1) detecta una falla en cada tier y una BD caída.
# Para cada experimento: inyecta UNA falla, ejecuta el runner completo y revierte. Desde la raíz del repo:
#   bash delivery1/scripts/verificar-runner.sh [R-1 R-2 ...] > delivery1/results/runner-fallas-inyectadas.txt 2>&1
# Sin argumentos ejecuta todos los experimentos; con argumentos, solo los indicados.
set -uo pipefail
root=$(git rev-parse --show-toplevel)
d1="$root/delivery1"; S="$d1/scripts"; M="$S/mutaciones"
cd "$d1"

runner() {
  pwsh -NoProfile -File ./run-tests.ps1 2>&1 | sed 's/\x1b\[[0-9;]*m//g' \
    | grep -E "^(FAIL|ERROR)|^===|exit code:" | head -60
  echo "# exit code del runner: ${PIPESTATUS[0]}"
}
psqlx() { docker compose exec -T kc-db psql -U keycloak -d keycloak -c "$1" 2>&1; }
want() { [[ $# -eq 0 ]] && return 0; [[ " ${SEL} " == *" $1 "* || -z "${SEL}" ]]; }
SEL="$*"

if want R-1; then
echo "##### R-1 tier datos: ALTER TABLE org DROP CONSTRAINT uk_org_name  ($(date -Iseconds))"
psqlx "ALTER TABLE org DROP CONSTRAINT uk_org_name"
runner
echo "## revertir"; psqlx "ALTER TABLE org ADD CONSTRAINT uk_org_name UNIQUE (realm_id, name)"
echo

fi
if want R-2; then
echo "##### R-2 tier logica: E-L1 (comparación de dominio invertida)"
bash "$S/inyectar-falla.sh" R-2 services/src/main/java/org/keycloak/organization/validator/OrganizationMemberValidator.java - "$M/E-L1-invertir-comparacion-dominio.py" runner
echo

fi
if want R-3; then
echo "##### R-3 tier api: E-A1 (sin requireManage en delete)"
bash "$S/inyectar-falla.sh" R-3 services/src/main/java/org/keycloak/organization/admin/resource/OrganizationResource.java - "$M/E-A1-quitar-requireManage-delete.py" runner
echo

fi
if want R-4; then
echo "##### R-4 tier ui: E-U1 (sin try/catch en save)"
bash "$S/inyectar-falla.sh" R-4 js/apps/admin-ui/src/organizations/DetailOrganization.tsx - "$M/E-U1-quitar-try-catch-save.py" runner
echo

fi
if want R-5; then
echo "##### R-5 kc-db apagada: docker compose stop kc-db  ($(date -Iseconds))"
docker compose stop kc-db 2>&1
runner
echo "## revertir: docker compose start kc-db"
docker compose start kc-db 2>&1
for i in $(seq 1 60); do
  st=$(docker inspect -f '{{.State.Health.Status}}' team-f-delivery1-kc-db-1 2>/dev/null)
  [[ "$st" == "healthy" ]] && { echo "kc-db: $st"; break; }; sleep 2
done
echo
fi
echo "##### Estado final: git status del código de producción (vacío = intacto)"
git -C "$root" status --porcelain keycloak/services/src/main keycloak/js/apps/admin-ui/src/organizations/DetailOrganization.tsx
echo "(fin $(date -Iseconds))"
