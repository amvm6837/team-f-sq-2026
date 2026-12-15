#!/bin/bash
# ui-tests: vitest en keycloak/js/apps/admin-ui (Node 24.22.2 + pnpm 11.1.1, versiones de keycloak/js/pom.xml).
#
#   docker compose run --rm ui-tests                 # instala (si hace falta) y corre vitest (todos o $UI_TESTS)
#   docker compose run --rm ui-tests test <filtro> [args vitest...]  # vitest solo sobre <filtro>
#   docker compose run --rm ui-tests install         # solo instala dependencias
#   docker compose run --rm ui-tests pnpm <args>     # pnpm libre (diagnóstico / dependencias de test)
#
# Se instala únicamente admin-ui y sus dependencias del workspace (--filter ...), con el lockfile
# congelado. El script "test" de admin-ui (wireit) compila antes ui-shared y keycloak-admin-client.
set -uo pipefail

t0=$(date +%s)
corepack enable >/dev/null 2>&1 || true
corepack prepare "pnpm@${PNPM_VERSION}" --activate >/dev/null
pnpm config set store-dir /pnpm-store >/dev/null
echo "[ui-tests] node $(node --version), pnpm $(pnpm --version)"

install() {
  pnpm install --frozen-lockfile --filter "@keycloak/keycloak-admin-ui..."
}

cmd="${1:-test}"; shift || true
rc=0
case "$cmd" in
  install)
    install || rc=$? ;;
  test)
    filter="${1:-${UI_TESTS:-}}"
    [[ $# -gt 0 ]] && shift
    # Argumentos extra para vitest (p. ej. --reporter=junit --outputFile.junit=/results/x.xml, --coverage ...)
    if [[ ! -x apps/admin-ui/node_modules/.bin/vitest ]]; then install || { rc=$?; echo "[ui-tests] install falló"; exit $rc; }; fi
    cd apps/admin-ui
    # wireit reenvía a vitest los argumentos que van después de "--".
    if [[ -n "$filter" ]]; then pnpm run test -- --reporter=verbose "$@" "$filter" || rc=$?
    else pnpm run test -- --reporter=verbose "$@" || rc=$?; fi ;;
  pnpm)
    # pnpm libre en keycloak/js (p. ej. agregar una dependencia de test: pnpm add -D ... --filter ...)
    pnpm "$@" || rc=$? ;;
  *)
    echo "[ui-tests] comando desconocido '$cmd' (install|test|pnpm)"; rc=2 ;;
esac
echo "[ui-tests] '$cmd' terminó con código $rc en $(( $(date +%s) - t0 )) s"
exit $rc
