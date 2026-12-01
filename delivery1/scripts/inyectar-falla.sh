#!/usr/bin/env bash
# Experimento "romper a propósito" sobre código de PRODUCCIÓN de keycloak/ (REQ-03/04/05, base de REQ-08).
#
#   bash delivery1/scripts/inyectar-falla.sh <ID> <archivo-relativo-a-keycloak> <tests> <mutacion.py> [java|ui]
#
#   java (por defecto): <tests> es el patrón -Dtest de surefire  -> docker compose run --rm java-tests test <tests>
#   ui:                 <tests> es el filtro de archivo de vitest  -> docker compose run --rm ui-tests test <tests>
#   runner:             ejecuta el comando unico de REQ-06 (pwsh run-tests.ps1, todos los tiers); <tests> se ignora
#
# <mutacion.py> define REEMPLAZOS = [("texto exacto original", "texto mutado"), ...]. Los textos se escriben con
# "\n"; el script los adapta a CRLF si el archivo usa CRLF. Cada texto original debe aparecer EXACTAMENTE una vez
# (si no, se aborta sin tocar nada).
# Pasos: aplica la mutación -> muestra el diff -> ejecuta los tests -> REVIERTE con `git checkout` -> verifica
# que el archivo quedó idéntico a HEAD. Imprime todo en stdout.
set -uo pipefail

id="$1"; file="$2"; tests="$3"; mutation="$4"; tier="${5:-java}"
root=$(git rev-parse --show-toplevel)
target="$root/keycloak/$file"

echo "=== Experimento $id ($tier): $(date -Iseconds)"
echo "archivo: keycloak/$file"
echo "tests:   $tests"

git -C "$root" diff --quiet -- "keycloak/$file" || { echo "ABORTA: keycloak/$file tiene cambios previos"; exit 2; }

python -I - "$target" "$mutation" <<'PY' || { echo "ABORTA: la mutación no se pudo aplicar"; exit 2; }
import sys, runpy
target, mutation = sys.argv[1], sys.argv[2]
pairs = runpy.run_path(mutation)["REEMPLAZOS"]
src = open(target, encoding="utf-8", newline="").read()
crlf = "\r\n" in src
norm = lambda s: s.replace("\r\n", "\n").replace("\n", "\r\n") if crlf else s.replace("\r\n", "\n")
for old, new in pairs:
    old, new = norm(old), norm(new)
    n = src.count(old)
    if n != 1:
        sys.exit(f"el texto original aparece {n} veces (se exige 1): {old!r}")
    src = src.replace(old, new)
open(target, "w", encoding="utf-8", newline="").write(src)
PY

echo "--- mutación aplicada (git diff):"
git -C "$root" --no-pager diff -U1 -- "keycloak/$file" | sed 's/\r$//'

echo "--- ejecución:"
if [[ "$tier" == "runner" ]]; then
  # Corre el comando unico de REQ-06 (todos los tiers) y muestra solo resumenes y lo que no sea PASS.
  ( cd "$root/delivery1" && pwsh -NoProfile -File ./run-tests.ps1 2>&1 )     | sed 's/\[[0-9;]*m//g' | grep -E "^(FAIL|ERROR)|^===|exit code:" | head -60
elif [[ "$tier" == "ui" ]]; then
  ( cd "$root/delivery1" && docker compose run --rm ui-tests test "$tests" 2>&1 ) \
    | sed 's/\x1b\[[0-9;]*m//g' | grep -E "✓|×|AssertionError|Expected|Received|expected|Tests |terminó" | head -60
else
  ( cd "$root/delivery1" && docker compose run --rm java-tests test "$tests" 2>&1 ) \
    | grep -E "Tests run:|FAILURE!|ERROR\]   [A-Za-z]|expected|BUILD|terminó" | grep -v "^\[ERROR\] *$" | head -60
fi
rc=${PIPESTATUS[0]}
echo "# exit code de los tests con la mutación: $rc"

git -C "$root" checkout -- "keycloak/$file"
if git -C "$root" diff --quiet -- "keycloak/$file"; then
  echo "--- revertido: keycloak/$file idéntico a HEAD"
else
  echo "--- ¡ATENCIÓN! keycloak/$file NO quedó idéntico a HEAD"; exit 3
fi
