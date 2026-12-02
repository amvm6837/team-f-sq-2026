#!/usr/bin/env bash
# S2 · lado CONSUMIDOR del contrato K2 (REQ-09): vitest con el keycloak-admin-client real, sin Keycloak.
#
#   bash scripts/s2-consumidor.sh [experimento] [contrato]
#     experimento: E2.1 | E2.2 (contrato mutado, ver scripts/s2-mutar-contrato.py)
#                  E2.3 (keyTransform clientId→client_id cambiado TEMPORALMENTE en el cliente; se revierte)
#     contrato:    ruta (dentro de delivery2/) de un contrato alternativo; por defecto contracts/organizations-api.json
#
# Deja results/s2-consumidor/<corrida>[-<experimento>]/ con vitest.log, vitest.json y veredictos.txt.
# Exit: el de vitest (0 solo si todos los tests pasan). Sin `|| true`.
set -euo pipefail
export MSYS_NO_PATHCONV=1
cd "$(dirname "$0")/.."

exp="${1:-}"
contract="${2:-contracts/organizations-api.json}"
run=$(date +%Y%m%d-%H%M%S)
dir="results/s2-consumidor/${run}${exp:+-${exp}}"
mkdir -p "$dir"

client_src="../keycloak/js/libs/keycloak-admin-client/src/resources/organizations.ts"
restore() {
  if [ -f "${dir}/organizations.ts.orig" ]; then
    cp "${dir}/organizations.ts.orig" "$client_src" && rm "${dir}/organizations.ts.orig"
    if git -C .. diff --quiet -- keycloak/js/libs/keycloak-admin-client/src/resources/organizations.ts; then
      echo "E2.3 revertido: git diff vacío en organizations.ts" | tee -a "${dir}/vitest.log"
    else
      echo "E2.3 NO revertido: revisar organizations.ts" | tee -a "${dir}/vitest.log"; exit 3
    fi
  fi
}
trap restore EXIT
if [ "$exp" = "E2.3" ]; then
  cp "$client_src" "${dir}/organizations.ts.orig"
  sed -i 's/clientId: "client_id",/clientId: "clientId",/' "$client_src"
  git -C .. diff -- keycloak/js/libs/keycloak-admin-client/src/resources/organizations.ts > "${dir}/E2.3.diff"
  echo "E2.3 aplicado temporalmente (diff en E2.3.diff)" | tee "${dir}/vitest.log"
fi

set +e
docker compose --profile contract run --rm --entrypoint bash \
  -e CONTRACT="/workspace/delivery2/${contract}" ui-contract -c "
    cd apps/admin-ui &&
    node_modules/.bin/vitest run --config /workspace/delivery2/contracts/consumer/vitest.config.mjs \
      --reporter=verbose --reporter=json --outputFile.json=/workspace/delivery2/${dir}/vitest.json;
    rc=\$?;
    node -e '
      const r = require(\"/workspace/delivery2/${dir}/vitest.json\");
      const lines = [];
      for (const f of r.testResults) for (const a of f.assertionResults) {
        const v = a.status === \"passed\" ? \"PASS \" : a.status === \"failed\" ? \"FAIL \" : \"SKIP \";
        const why = a.failureMessages && a.failureMessages.length ? \"  ← \" + a.failureMessages[0].split(\"\\n\")[0] : \"\";
        lines.push(v + \" \" + a.title + \"  (\" + Math.round(a.duration || 0) + \" ms)\" + why);
      }
      require(\"fs\").writeFileSync(\"/workspace/delivery2/${dir}/veredictos.txt\", lines.join(\"\\n\") + \"\\n\");
    ';
    exit \$rc" 2>&1 | tee -a "${dir}/vitest.log"
rc=${PIPESTATUS[0]}
set -e
echo "-- vitest exit=${rc} | contrato=${contract}" | tee -a "${dir}/vitest.log"
if [ -f "${dir}/veredictos.txt" ]; then cat "${dir}/veredictos.txt"; else echo "(sin veredictos: ver vitest.log)"; fi
exit "$rc"
