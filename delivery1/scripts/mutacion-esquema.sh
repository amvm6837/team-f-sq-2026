#!/usr/bin/env bash
# REQ-07 · Mutación del esquema (tier de datos). Cada mutante altera UNA restricción de ORG / ORG_DOMAIN
# (la "quita" o le cambia el alcance), se ejecuta la suite SQL completa y se restaura.
#   MUERTO     = la suite termina con exit != 0 y al menos un caso pasa a FAIL.
#   SOBREVIVE  = la suite sigue en verde (la restricción no está cubierta por ningún oráculo).
# Desde la raíz del repo (kc-db debe estar healthy):
#   bash delivery1/scripts/mutacion-esquema.sh [aceptados] > delivery1/results/mutacion-esquema.txt 2>&1
#   (sin argumento: mutantes que quitan/relajan restricciones; "aceptados": mutantes sobre-restrictivos, REQ-08)
set -uo pipefail
cd "$(git rev-parse --show-toplevel)/delivery1"

psqlx() { docker compose exec -T kc-db psql -X -q -v ON_ERROR_STOP=1 -U keycloak -d keycloak -c "$1" 2>&1; }

# ID | descripción | SQL que crea el mutante | SQL que lo revierte
MUTANTES=(
"M-D01|ORG.ENABLED sin NOT NULL|ALTER TABLE org ALTER COLUMN enabled DROP NOT NULL|ALTER TABLE org ALTER COLUMN enabled SET NOT NULL"
"M-D02|ORG.REALM_ID sin NOT NULL|ALTER TABLE org ALTER COLUMN realm_id DROP NOT NULL|ALTER TABLE org ALTER COLUMN realm_id SET NOT NULL"
"M-D03|ORG.GROUP_ID sin NOT NULL|ALTER TABLE org ALTER COLUMN group_id DROP NOT NULL|ALTER TABLE org ALTER COLUMN group_id SET NOT NULL"
"M-D04|ORG.NAME sin NOT NULL|ALTER TABLE org ALTER COLUMN name DROP NOT NULL|ALTER TABLE org ALTER COLUMN name SET NOT NULL"
"M-D05|ORG.ALIAS sin NOT NULL|ALTER TABLE org ALTER COLUMN alias DROP NOT NULL|ALTER TABLE org ALTER COLUMN alias SET NOT NULL"
"M-D06|ORG.NAME VARCHAR(255)->VARCHAR(256)|ALTER TABLE org ALTER COLUMN name TYPE varchar(256)|ALTER TABLE org ALTER COLUMN name TYPE varchar(255)"
"M-D07|ORG.DESCRIPTION VARCHAR(4000)->VARCHAR(4001)|ALTER TABLE org ALTER COLUMN description TYPE varchar(4001)|ALTER TABLE org ALTER COLUMN description TYPE varchar(4000)"
"M-D08|ORG.REDIRECT_URL VARCHAR(2048)->VARCHAR(2049)|ALTER TABLE org ALTER COLUMN redirect_url TYPE varchar(2049)|ALTER TABLE org ALTER COLUMN redirect_url TYPE varchar(2048)"
"M-D09|sin UK_ORG_NAME|ALTER TABLE org DROP CONSTRAINT uk_org_name|ALTER TABLE org ADD CONSTRAINT uk_org_name UNIQUE (realm_id, name)"
"M-D10|UK_ORG_NAME global (NAME) en vez de por realm|ALTER TABLE org DROP CONSTRAINT uk_org_name; ALTER TABLE org ADD CONSTRAINT uk_org_name UNIQUE (name)|ALTER TABLE org DROP CONSTRAINT uk_org_name; ALTER TABLE org ADD CONSTRAINT uk_org_name UNIQUE (realm_id, name)"
"M-D11|sin UK_ORG_ALIAS|ALTER TABLE org DROP CONSTRAINT uk_org_alias|ALTER TABLE org ADD CONSTRAINT uk_org_alias UNIQUE (realm_id, alias)"
"M-D12|UK_ORG_ALIAS global (ALIAS) en vez de por realm|ALTER TABLE org DROP CONSTRAINT uk_org_alias; ALTER TABLE org ADD CONSTRAINT uk_org_alias UNIQUE (alias)|ALTER TABLE org DROP CONSTRAINT uk_org_alias; ALTER TABLE org ADD CONSTRAINT uk_org_alias UNIQUE (realm_id, alias)"
"M-D13|sin UK_ORG_GROUP|ALTER TABLE org DROP CONSTRAINT uk_org_group|ALTER TABLE org ADD CONSTRAINT uk_org_group UNIQUE (group_id)"
"M-D14|UK_ORG_GROUP por realm (REALM_ID, GROUP_ID)|ALTER TABLE org DROP CONSTRAINT uk_org_group; ALTER TABLE org ADD CONSTRAINT uk_org_group UNIQUE (realm_id, group_id)|ALTER TABLE org DROP CONSTRAINT uk_org_group; ALTER TABLE org ADD CONSTRAINT uk_org_group UNIQUE (group_id)"
"M-D15|ORG_DOMAIN.VERIFIED sin NOT NULL|ALTER TABLE org_domain ALTER COLUMN verified DROP NOT NULL|ALTER TABLE org_domain ALTER COLUMN verified SET NOT NULL"
"M-D16|ORG_DOMAIN.ORG_ID sin NOT NULL|ALTER TABLE org_domain ALTER COLUMN org_id DROP NOT NULL|ALTER TABLE org_domain ALTER COLUMN org_id SET NOT NULL"
"M-D17|ORG_DOMAIN.REALM_ID sin NOT NULL|ALTER TABLE org_domain ALTER COLUMN realm_id DROP NOT NULL|ALTER TABLE org_domain ALTER COLUMN realm_id SET NOT NULL"
"M-D18|ORG_DOMAIN.AUTO_REDIRECT sin NOT NULL|ALTER TABLE org_domain ALTER COLUMN auto_redirect DROP NOT NULL|ALTER TABLE org_domain ALTER COLUMN auto_redirect SET NOT NULL"
"M-D19|ORG_DOMAIN.AUTO_REDIRECT sin DEFAULT|ALTER TABLE org_domain ALTER COLUMN auto_redirect DROP DEFAULT|ALTER TABLE org_domain ALTER COLUMN auto_redirect SET DEFAULT false"
"M-D20|ORG_DOMAIN.AUTO_REDIRECT DEFAULT true|ALTER TABLE org_domain ALTER COLUMN auto_redirect SET DEFAULT true|ALTER TABLE org_domain ALTER COLUMN auto_redirect SET DEFAULT false"
"M-D21|ORG_DOMAIN.NAME VARCHAR(255)->VARCHAR(256)|ALTER TABLE org_domain ALTER COLUMN name TYPE varchar(256)|ALTER TABLE org_domain ALTER COLUMN name TYPE varchar(255)"
"M-D22|sin UK_ORG_DOMAIN_REALM_NAME|ALTER TABLE org_domain DROP CONSTRAINT uk_org_domain_realm_name|ALTER TABLE org_domain ADD CONSTRAINT uk_org_domain_realm_name UNIQUE (realm_id, name)"
"M-D23|UK_ORG_DOMAIN_REALM_NAME por org (ORG_ID, NAME) en vez de por realm|ALTER TABLE org_domain DROP CONSTRAINT uk_org_domain_realm_name; ALTER TABLE org_domain ADD CONSTRAINT uk_org_domain_realm_name UNIQUE (org_id, name)|ALTER TABLE org_domain DROP CONSTRAINT uk_org_domain_realm_name; ALTER TABLE org_domain ADD CONSTRAINT uk_org_domain_realm_name UNIQUE (realm_id, name)"
"M-D24|sin FK_ORG_DOMAIN_ORG|ALTER TABLE org_domain DROP CONSTRAINT fk_org_domain_org|ALTER TABLE org_domain ADD CONSTRAINT fk_org_domain_org FOREIGN KEY (org_id) REFERENCES org(id) ON DELETE CASCADE"
"M-D25|FK_ORG_DOMAIN_ORG ON DELETE CASCADE->NO ACTION|ALTER TABLE org_domain DROP CONSTRAINT fk_org_domain_org; ALTER TABLE org_domain ADD CONSTRAINT fk_org_domain_org FOREIGN KEY (org_id) REFERENCES org(id)|ALTER TABLE org_domain DROP CONSTRAINT fk_org_domain_org; ALTER TABLE org_domain ADD CONSTRAINT fk_org_domain_org FOREIGN KEY (org_id) REFERENCES org(id) ON DELETE CASCADE"
"M-D26|sin FK_ORG_DOMAIN_IDP|ALTER TABLE org_domain DROP CONSTRAINT fk_org_domain_idp|ALTER TABLE org_domain ADD CONSTRAINT fk_org_domain_idp FOREIGN KEY (idp_id) REFERENCES identity_provider(internal_id) ON DELETE SET NULL"
"M-D27|FK_ORG_DOMAIN_IDP ON DELETE SET NULL->CASCADE|ALTER TABLE org_domain DROP CONSTRAINT fk_org_domain_idp; ALTER TABLE org_domain ADD CONSTRAINT fk_org_domain_idp FOREIGN KEY (idp_id) REFERENCES identity_provider(internal_id) ON DELETE CASCADE|ALTER TABLE org_domain DROP CONSTRAINT fk_org_domain_idp; ALTER TABLE org_domain ADD CONSTRAINT fk_org_domain_idp FOREIGN KEY (idp_id) REFERENCES identity_provider(internal_id) ON DELETE SET NULL"
"M-D28|sin PK (ID, NAME) de ORG_DOMAIN|ALTER TABLE org_domain DROP CONSTRAINT \"ORG_DOMAIN_pkey\"|ALTER TABLE org_domain ADD CONSTRAINT \"ORG_DOMAIN_pkey\" PRIMARY KEY (id, name)"
"M-D29|PK de ORG_DOMAIN solo (ID) en vez de (ID, NAME)|ALTER TABLE org_domain DROP CONSTRAINT \"ORG_DOMAIN_pkey\"; ALTER TABLE org_domain ADD CONSTRAINT \"ORG_DOMAIN_pkey\" PRIMARY KEY (id)|ALTER TABLE org_domain DROP CONSTRAINT \"ORG_DOMAIN_pkey\"; ALTER TABLE org_domain ADD CONSTRAINT \"ORG_DOMAIN_pkey\" PRIMARY KEY (id, name)"
"M-D30|ORG_DOMAIN.ID sin NOT NULL (exige quitar la PK, que lo implica)|ALTER TABLE org_domain DROP CONSTRAINT \"ORG_DOMAIN_pkey\"; ALTER TABLE org_domain ALTER COLUMN id DROP NOT NULL|ALTER TABLE org_domain ALTER COLUMN id SET NOT NULL; ALTER TABLE org_domain ADD CONSTRAINT \"ORG_DOMAIN_pkey\" PRIMARY KEY (id, name)"
)

# Modo "aceptados" (REQ-08): mutantes SOBRE-RESTRICTIVOS. Agregan una regla espuria que rechaza filas
# válidas; sirven para demostrar que los casos del lado ACEPTADO de cada restricción también pueden fallar.
if [[ "${1:-}" == "aceptados" ]]; then
MUTANTES=(
"A-01|ORG: CHECK espurio REDIRECT_URL IS NULL|ALTER TABLE org ADD CONSTRAINT sqm_chk CHECK (redirect_url IS NULL)|ALTER TABLE org DROP CONSTRAINT sqm_chk"
"A-02|ORG.DESCRIPTION NOT NULL espurio|ALTER TABLE org ALTER COLUMN description SET NOT NULL|ALTER TABLE org ALTER COLUMN description DROP NOT NULL"
"A-03|ORG.NAME VARCHAR(255)->VARCHAR(254)|ALTER TABLE org ALTER COLUMN name TYPE varchar(254)|ALTER TABLE org ALTER COLUMN name TYPE varchar(255)"
"A-04|ORG.REDIRECT_URL VARCHAR(2048)->VARCHAR(2047)|ALTER TABLE org ALTER COLUMN redirect_url TYPE varchar(2047)|ALTER TABLE org ALTER COLUMN redirect_url TYPE varchar(2048)"
"A-05|ORG.DESCRIPTION VARCHAR(4000)->VARCHAR(3999)|ALTER TABLE org ALTER COLUMN description TYPE varchar(3999)|ALTER TABLE org ALTER COLUMN description TYPE varchar(4000)"
"A-06|ORG: UNIQUE (REALM_ID) espurio (una org por realm)|ALTER TABLE org ADD CONSTRAINT sqm_uk UNIQUE (realm_id)|ALTER TABLE org DROP CONSTRAINT sqm_uk"
"A-07|ORG: UNIQUE (ENABLED) espurio (una sola org habilitada)|ALTER TABLE org ADD CONSTRAINT sqm_uk UNIQUE (enabled)|ALTER TABLE org DROP CONSTRAINT sqm_uk"
"A-08|ORG: FK REALM_ID -> catálogo de realms (la FK que falta, H-D1; el catálogo contiene los realms de los fixtures)|CREATE TABLE sqm_realm (id varchar(255) PRIMARY KEY); INSERT INTO sqm_realm VALUES ('sqt-realm-a'), ('sqt-realm-b'); ALTER TABLE org ADD CONSTRAINT sqm_fk FOREIGN KEY (realm_id) REFERENCES sqm_realm(id)|ALTER TABLE org DROP CONSTRAINT sqm_fk; DROP TABLE sqm_realm"
"A-09|ORG_DOMAIN: CHECK espurio IDP_ID IS NULL|ALTER TABLE org_domain ADD CONSTRAINT sqm_chk CHECK (idp_id IS NULL)|ALTER TABLE org_domain DROP CONSTRAINT sqm_chk"
"A-10|ORG_DOMAIN.NAME VARCHAR(255)->VARCHAR(254)|ALTER TABLE org_domain ALTER COLUMN name TYPE varchar(254)|ALTER TABLE org_domain ALTER COLUMN name TYPE varchar(255)"
"A-11|UK_ORG_DOMAIN_REALM_NAME global (NAME)|ALTER TABLE org_domain DROP CONSTRAINT uk_org_domain_realm_name; ALTER TABLE org_domain ADD CONSTRAINT uk_org_domain_realm_name UNIQUE (name)|ALTER TABLE org_domain DROP CONSTRAINT uk_org_domain_realm_name; ALTER TABLE org_domain ADD CONSTRAINT uk_org_domain_realm_name UNIQUE (realm_id, name)"
"A-12|Coherencia de realm exigida: FK (ORG_ID, REALM_ID) -> ORG(ID, REALM_ID) (la restricción que falta, H-D2)|ALTER TABLE org ADD CONSTRAINT sqm_uk UNIQUE (id, realm_id); ALTER TABLE org_domain ADD CONSTRAINT sqm_fk FOREIGN KEY (org_id, realm_id) REFERENCES org(id, realm_id)|ALTER TABLE org_domain DROP CONSTRAINT sqm_fk; ALTER TABLE org DROP CONSTRAINT sqm_uk"
"A-13|ORG_DOMAIN.NAME sin NOT NULL (exige quitar la PK, que lo implica)|ALTER TABLE org_domain DROP CONSTRAINT \"ORG_DOMAIN_pkey\"; ALTER TABLE org_domain ALTER COLUMN name DROP NOT NULL|ALTER TABLE org_domain ALTER COLUMN name SET NOT NULL; ALTER TABLE org_domain ADD CONSTRAINT \"ORG_DOMAIN_pkey\" PRIMARY KEY (id, name)"
"A-14|ORG.ENABLED sin NOT NULL y con DEFAULT true (EX-1.5 debe seguir rechazando el NULL explícito)|ALTER TABLE org ALTER COLUMN enabled DROP NOT NULL; ALTER TABLE org ALTER COLUMN enabled SET DEFAULT true|ALTER TABLE org ALTER COLUMN enabled DROP DEFAULT; ALTER TABLE org ALTER COLUMN enabled SET NOT NULL"
)
fi

echo "# Mutación del esquema ORG / ORG_DOMAIN · $(date -Iseconds) · ${#MUTANTES[@]} mutantes"
echo "# Comando por mutante: docker compose run --rm --no-deps sql-tests"
echo
muertos=0; vivos=0; tabla=()
for m in "${MUTANTES[@]}"; do
  IFS='|' read -r id desc mut rev <<< "$m"
  echo "===== $id $desc"
  echo "mutar:    $mut"
  if ! out=$(psqlx "$mut"); then echo "ABORTA: no se pudo crear el mutante: $out"; exit 2; fi
  salida=$(docker compose run --rm --no-deps sql-tests 2>&1)
  rc=$?
  fails=$(echo "$salida" | grep -E '^FAIL ' | awk '{print $2}' | paste -sd, -)
  echo "$salida" | grep -E '^FAIL |RESUMEN' | sed 's/^/  /'
  if [[ $rc -ne 0 && -n "$fails" ]]; then estado="MUERTO"; muertos=$((muertos+1))
  elif [[ $rc -ne 0 ]]; then estado="ERROR";
  else estado="SOBREVIVE"; vivos=$((vivos+1)); fi
  echo "resultado: $estado (exit $rc) · casos en FAIL: ${fails:-ninguno}"
  echo "revertir: $rev"
  if ! out=$(psqlx "$rev"); then echo "ABORTA: no se pudo revertir: $out"; exit 3; fi
  tabla+=("| $id | $desc | $estado | ${fails:-—} |")
  echo
done

echo "===== Tabla"
echo "| Mutante | Cambio en el esquema | Resultado | Casos que lo matan |"
echo "|---|---|---|---|"
printf '%s\n' "${tabla[@]}"
total=${#MUTANTES[@]}
echo
echo "MUTATION SCORE (esquema): $muertos muertos de $total = $(( 100 * muertos / total ))% · sobreviven: $vivos"
if [[ "${1:-}" == "aceptados" ]]; then
  # EX-1.7: la PK de ORG la referencian 4 FKs; se muta una COPIA de la BD (CASCADE) y se descarta.
  echo; echo "===== A-15 sin PK de ORG (en la copia kc_mut, DROP ... CASCADE)"
  docker compose exec -T kc-db psql -X -q -v ON_ERROR_STOP=1 -U keycloak -d postgres -c "DROP DATABASE IF EXISTS kc_mut" -c "CREATE DATABASE kc_mut TEMPLATE keycloak" 2>&1
  docker compose exec -T kc-db psql -X -q -v ON_ERROR_STOP=1 -U keycloak -d kc_mut -c 'ALTER TABLE org DROP CONSTRAINT "ORG_pkey" CASCADE' 2>&1
  salida=$(docker compose run --rm --no-deps -e PGDATABASE=kc_mut sql-tests 10-org.sql 2>&1); rc=$?
  fails=$(echo "$salida" | grep -E '^FAIL ' | awk '{print $2}' | paste -sd, -)
  echo "$salida" | grep -E '^FAIL |RESUMEN' | sed 's/^/  /'
  [[ $rc -ne 0 && -n "$fails" ]] && echo "resultado: MUERTO (exit $rc) · casos en FAIL: $fails" || echo "resultado: SOBREVIVE/ERROR (exit $rc)"
  echo "| A-15 | sin PK de ORG (copia de la BD) | $([[ $rc -ne 0 && -n "$fails" ]] && echo MUERTO || echo SOBREVIVE) | ${fails:-—} |"
  docker compose exec -T kc-db psql -X -q -U keycloak -d postgres -c "DROP DATABASE kc_mut" 2>&1 && echo "copia kc_mut eliminada"
fi
echo
echo "===== Esquema restaurado (schema-check):"
docker compose run --rm schema-check 2>&1 | grep -E "SCHEMA-CHECK|FAIL"
