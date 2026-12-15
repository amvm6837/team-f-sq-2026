#!/bin/sh
# sql-tests: ejecuta cada archivo .sql con psql y ON_ERROR_STOP=1.
#   docker compose run --rm sql-tests                      -> todos los /tests/*.sql (orden alfabético)
#   docker compose run --rm sql-tests archivo.sql          -> solo los indicados (nombre relativo a tests/sql;
#                                                             sin "/" inicial, para que Git Bash no lo convierta
#                                                             en una ruta de Windows)
# Un archivo PASA si psql termina con código 0. Exit code final != 0 si algún archivo falla.
set -u

if [ "$#" -gt 0 ]; then
  files=""; for a in "$@"; do files="$files /tests/$(basename "$a")"; done
else
  # Los archivos "_*.sql" son includes (helpers de aserción), no suites.
  files=$(ls /tests/*.sql 2>/dev/null | grep -v '^/tests/_' | sort)
fi
[ -z "$files" ] && { echo "sql-tests: no hay archivos .sql"; exit 2; }

pass=0; fail=0
for f in $files; do
  echo "----- $f"
  if psql -X -q -v ON_ERROR_STOP=1 -f "$f"; then
    echo "SUITE PASS $f"; pass=$((pass + 1))
  else
    echo "SUITE FAIL $f"; fail=$((fail + 1))
  fi
done
echo "sql-tests: $pass archivo(s) PASS, $fail archivo(s) FAIL"
[ "$fail" -eq 0 ]
