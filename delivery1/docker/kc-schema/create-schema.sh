#!/bin/bash
# kc-schema: crea el esquema real de Keycloak en kc-db con sus propios changelogs Liquibase.
# "kc.sh export" arranca Keycloak sin servidor HTTP, inicializa la conexión JPA (lo que
# ejecuta la migración Liquibase pendiente) y termina con exit code propio. Si el esquema
# ya existe, Liquibase no hace nada y el comando es idempotente.
set -euo pipefail

echo "[kc-schema] esperando a kc-db:5432 ..."
for i in $(seq 1 60); do
  if (exec 3<>/dev/tcp/kc-db/5432) 2>/dev/null; then echo "[kc-schema] kc-db acepta conexiones"; break; fi
  [[ $i == 60 ]] && { echo "[kc-schema] ERROR: kc-db no responde"; exit 1; }
  sleep 2
done

start=$(date +%s)
rc=0
/opt/keycloak/bin/kc.sh export --dir /tmp/kc-export --users skip || rc=$?
echo "[kc-schema] kc.sh export terminó con código ${rc} en $(( $(date +%s) - start )) s"
exit $rc
