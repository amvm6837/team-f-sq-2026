-- Suite de datos: tabla ORG (REQ-02).
-- Contrato (changelogs 25.0.0-org, 26.0.0-org-alias y 26.0.0-33201-org-redirect-url; verificado en
-- results/schema-check.txt):
--   PK(ID); NOT NULL en ENABLED, REALM_ID, GROUP_ID, NAME, ALIAS; NAME y ALIAS VARCHAR(255),
--   DESCRIPTION VARCHAR(4000), REDIRECT_URL VARCHAR(2048);
--   UK_ORG_NAME (REALM_ID, NAME), UK_ORG_ALIAS (REALM_ID, ALIAS), UK_ORG_GROUP (GROUP_ID).
--   No hay FK de REALM_ID ni de GROUP_ID (catálogo): no hace falta crear realms ni grupos.
-- Aislamiento: toda la suite corre en UNA transacción que termina en ROLLBACK. Cada caso va entre
-- SAVEPOINT y ROLLBACK TO SAVEPOINT, así que ningún caso ve datos de otro.
\ir _helpers.sql
\echo '== Suite ORG'
BEGIN;

-- ---------- Partición de equivalencia: clases válidas ----------
SAVEPOINT caso;
SELECT pg_temp.sq_case('EP-1.1', 'fila válida completa se acepta y se guarda tal cual',
  $q$INSERT INTO org (id, enabled, realm_id, group_id, name, alias, description, redirect_url)
     VALUES ('sqt-org-1', true, 'sqt-realm-a', 'sqt-group-1', 'Acme', 'acme', 'Org de prueba', 'https://acme.example/')$q$,
  '00000', NULL,
  $q$SELECT string_agg(concat_ws('|', enabled::text, realm_id, group_id, name, alias, description, redirect_url), ';')
     FROM org WHERE id = 'sqt-org-1'$q$,
  'true|sqt-realm-a|sqt-group-1|Acme|acme|Org de prueba|https://acme.example/');
ROLLBACK TO SAVEPOINT caso;

SAVEPOINT caso;
SELECT pg_temp.sq_case('EP-1.2', 'sin DESCRIPTION ni REDIRECT_URL se acepta y ambos quedan NULL',
  $q$INSERT INTO org (id, enabled, realm_id, group_id, name, alias)
     VALUES ('sqt-org-1', false, 'sqt-realm-a', 'sqt-group-1', 'Acme', 'acme')$q$,
  '00000', NULL,
  $q$SELECT count(*) FILTER (WHERE description IS NULL AND redirect_url IS NULL)::text FROM org WHERE id = 'sqt-org-1'$q$,
  '1');
ROLLBACK TO SAVEPOINT caso;

-- ---------- Partición de equivalencia: clases inválidas (obligatorio ausente) ----------
SAVEPOINT caso;
SELECT pg_temp.sq_case('EX-1.1', 'NAME NULL se rechaza por NOT NULL',
  $q$INSERT INTO org (id, enabled, realm_id, group_id, name, alias) VALUES ('sqt-org-1', true, 'sqt-realm-a', 'sqt-group-1', NULL, 'acme')$q$,
  '23502');
ROLLBACK TO SAVEPOINT caso;

SAVEPOINT caso;
SELECT pg_temp.sq_case('EX-1.2', 'ALIAS NULL se rechaza por NOT NULL',
  $q$INSERT INTO org (id, enabled, realm_id, group_id, name, alias) VALUES ('sqt-org-1', true, 'sqt-realm-a', 'sqt-group-1', 'Acme', NULL)$q$,
  '23502');
ROLLBACK TO SAVEPOINT caso;

SAVEPOINT caso;
SELECT pg_temp.sq_case('EX-1.3', 'REALM_ID NULL se rechaza por NOT NULL',
  $q$INSERT INTO org (id, enabled, realm_id, group_id, name, alias) VALUES ('sqt-org-1', true, NULL, 'sqt-group-1', 'Acme', 'acme')$q$,
  '23502');
ROLLBACK TO SAVEPOINT caso;

SAVEPOINT caso;
SELECT pg_temp.sq_case('EX-1.4', 'GROUP_ID NULL se rechaza por NOT NULL',
  $q$INSERT INTO org (id, enabled, realm_id, group_id, name, alias) VALUES ('sqt-org-1', true, 'sqt-realm-a', NULL, 'Acme', 'acme')$q$,
  '23502');
ROLLBACK TO SAVEPOINT caso;

SAVEPOINT caso;
SELECT pg_temp.sq_case('EX-1.5', 'ENABLED NULL se rechaza por NOT NULL',
  $q$INSERT INTO org (id, enabled, realm_id, group_id, name, alias) VALUES ('sqt-org-1', NULL, 'sqt-realm-a', 'sqt-group-1', 'Acme', 'acme')$q$,
  '23502');
ROLLBACK TO SAVEPOINT caso;

-- ---------- Análisis de valores límite: longitudes ----------
SAVEPOINT caso;
SELECT pg_temp.sq_case('BV-1.1', 'NAME de 255 caracteres (límite) se acepta completo',
  $q$INSERT INTO org (id, enabled, realm_id, group_id, name, alias) VALUES ('sqt-org-1', true, 'sqt-realm-a', 'sqt-group-1', repeat('n', 255), 'acme')$q$,
  '00000', NULL,
  $q$SELECT length(name)::text FROM org WHERE id = 'sqt-org-1'$q$, '255');
ROLLBACK TO SAVEPOINT caso;

SAVEPOINT caso;
SELECT pg_temp.sq_case('BV-1.2', 'NAME de 256 caracteres (límite+1) se rechaza',
  $q$INSERT INTO org (id, enabled, realm_id, group_id, name, alias) VALUES ('sqt-org-1', true, 'sqt-realm-a', 'sqt-group-1', repeat('n', 256), 'acme')$q$,
  '22001');
ROLLBACK TO SAVEPOINT caso;

SAVEPOINT caso;
SELECT pg_temp.sq_case('BV-1.3', 'REDIRECT_URL de 2048 caracteres (límite) se acepta completa',
  $q$INSERT INTO org (id, enabled, realm_id, group_id, name, alias, redirect_url)
     VALUES ('sqt-org-1', true, 'sqt-realm-a', 'sqt-group-1', 'Acme', 'acme', 'https://a.example/' || repeat('u', 2048 - 18))$q$,
  '00000', NULL,
  $q$SELECT length(redirect_url)::text FROM org WHERE id = 'sqt-org-1'$q$, '2048');
ROLLBACK TO SAVEPOINT caso;

SAVEPOINT caso;
SELECT pg_temp.sq_case('BV-1.4', 'REDIRECT_URL de 2049 caracteres (límite+1) se rechaza',
  $q$INSERT INTO org (id, enabled, realm_id, group_id, name, alias, redirect_url)
     VALUES ('sqt-org-1', true, 'sqt-realm-a', 'sqt-group-1', 'Acme', 'acme', 'https://a.example/' || repeat('u', 2049 - 18))$q$,
  '22001');
ROLLBACK TO SAVEPOINT caso;

SAVEPOINT caso;
SELECT pg_temp.sq_case('BV-1.5', 'DESCRIPTION de 4000 caracteres (límite) se acepta completa',
  $q$INSERT INTO org (id, enabled, realm_id, group_id, name, alias, description)
     VALUES ('sqt-org-1', true, 'sqt-realm-a', 'sqt-group-1', 'Acme', 'acme', repeat('d', 4000))$q$,
  '00000', NULL,
  $q$SELECT length(description)::text FROM org WHERE id = 'sqt-org-1'$q$, '4000');
ROLLBACK TO SAVEPOINT caso;

SAVEPOINT caso;
SELECT pg_temp.sq_case('BV-1.6', 'DESCRIPTION de 4001 caracteres (límite+1) se rechaza',
  $q$INSERT INTO org (id, enabled, realm_id, group_id, name, alias, description)
     VALUES ('sqt-org-1', true, 'sqt-realm-a', 'sqt-group-1', 'Acme', 'acme', repeat('d', 4001))$q$,
  '22001');
ROLLBACK TO SAVEPOINT caso;

-- ---------- Tabla de decisión: unicidad del nombre (mismo realm × mismo nombre) ----------
-- Fixture común: org base ('sqt-realm-a', 'Acme'). La segunda org siempre tiene ALIAS y GROUP_ID
-- propios, para que la única regla que pueda disparar sea UK_ORG_NAME.
SAVEPOINT caso;
SELECT pg_temp.sq_new_org('sqt-org-base', 'sqt-realm-a', 'sqt-group-base', 'Acme', 'acme') \g /dev/null
SELECT pg_temp.sq_case('DT-1.1', 'mismo realm y mismo nombre se rechaza por UK_ORG_NAME',
  $q$INSERT INTO org (id, enabled, realm_id, group_id, name, alias) VALUES ('sqt-org-2', true, 'sqt-realm-a', 'sqt-group-2', 'Acme', 'acme-2')$q$,
  '23505', 'uk_org_name');
ROLLBACK TO SAVEPOINT caso;

SAVEPOINT caso;
SELECT pg_temp.sq_new_org('sqt-org-base', 'sqt-realm-a', 'sqt-group-base', 'Acme', 'acme') \g /dev/null
SELECT pg_temp.sq_case('DT-1.2', 'mismo realm y otro nombre se acepta',
  $q$INSERT INTO org (id, enabled, realm_id, group_id, name, alias) VALUES ('sqt-org-2', true, 'sqt-realm-a', 'sqt-group-2', 'Globex', 'acme-2')$q$,
  '00000', NULL,
  $q$SELECT count(*)::text FROM org WHERE realm_id = 'sqt-realm-a'$q$, '2');
ROLLBACK TO SAVEPOINT caso;

SAVEPOINT caso;
SELECT pg_temp.sq_new_org('sqt-org-base', 'sqt-realm-a', 'sqt-group-base', 'Acme', 'acme') \g /dev/null
SELECT pg_temp.sq_case('DT-1.3', 'otro realm y mismo nombre se acepta (la unicidad es por realm)',
  $q$INSERT INTO org (id, enabled, realm_id, group_id, name, alias) VALUES ('sqt-org-2', true, 'sqt-realm-b', 'sqt-group-2', 'Acme', 'acme-2')$q$,
  '00000', NULL,
  $q$SELECT count(*)::text FROM org WHERE name = 'Acme' AND id LIKE 'sqt-%'$q$, '2');
ROLLBACK TO SAVEPOINT caso;

SAVEPOINT caso;
SELECT pg_temp.sq_new_org('sqt-org-base', 'sqt-realm-a', 'sqt-group-base', 'Acme', 'acme') \g /dev/null
SELECT pg_temp.sq_case('DT-1.4', 'otro realm y otro nombre se acepta',
  $q$INSERT INTO org (id, enabled, realm_id, group_id, name, alias) VALUES ('sqt-org-2', true, 'sqt-realm-b', 'sqt-group-2', 'Globex', 'acme-2')$q$,
  '00000', NULL,
  $q$SELECT count(*)::text FROM org WHERE id LIKE 'sqt-%'$q$, '2');
ROLLBACK TO SAVEPOINT caso;

-- ---------- Tabla de decisión: unicidad del alias por realm ----------
SAVEPOINT caso;
SELECT pg_temp.sq_new_org('sqt-org-base', 'sqt-realm-a', 'sqt-group-base', 'Acme', 'acme') \g /dev/null
SELECT pg_temp.sq_case('DT-1.5', 'mismo realm y mismo alias (otro nombre) se rechaza por UK_ORG_ALIAS',
  $q$INSERT INTO org (id, enabled, realm_id, group_id, name, alias) VALUES ('sqt-org-2', true, 'sqt-realm-a', 'sqt-group-2', 'Globex', 'acme')$q$,
  '23505', 'uk_org_alias');
ROLLBACK TO SAVEPOINT caso;

SAVEPOINT caso;
SELECT pg_temp.sq_new_org('sqt-org-base', 'sqt-realm-a', 'sqt-group-base', 'Acme', 'acme') \g /dev/null
SELECT pg_temp.sq_case('DT-1.6', 'otro realm y mismo alias se acepta',
  $q$INSERT INTO org (id, enabled, realm_id, group_id, name, alias) VALUES ('sqt-org-2', true, 'sqt-realm-b', 'sqt-group-2', 'Globex', 'acme')$q$,
  '00000', NULL,
  $q$SELECT count(*)::text FROM org WHERE alias = 'acme' AND id LIKE 'sqt-%'$q$, '2');
ROLLBACK TO SAVEPOINT caso;

-- ---------- Excepcionales ----------
SAVEPOINT caso;
SELECT pg_temp.sq_new_org('sqt-org-base', 'sqt-realm-a', 'sqt-group-base', 'Acme', 'acme') \g /dev/null
SELECT pg_temp.sq_case('EX-1.6', 'dos orgs con el mismo GROUP_ID (aun en otro realm) se rechaza por UK_ORG_GROUP',
  $q$INSERT INTO org (id, enabled, realm_id, group_id, name, alias) VALUES ('sqt-org-2', true, 'sqt-realm-b', 'sqt-group-base', 'Globex', 'globex')$q$,
  '23505', 'uk_org_group');
ROLLBACK TO SAVEPOINT caso;

SAVEPOINT caso;
SELECT pg_temp.sq_new_org('sqt-org-base', 'sqt-realm-a', 'sqt-group-base', 'Acme', 'acme') \g /dev/null
SELECT pg_temp.sq_case('EX-1.7', 'ID repetido se rechaza por la PK',
  $q$INSERT INTO org (id, enabled, realm_id, group_id, name, alias) VALUES ('sqt-org-base', true, 'sqt-realm-b', 'sqt-group-2', 'Globex', 'globex')$q$,
  '23505', 'ORG_pkey');
ROLLBACK TO SAVEPOINT caso;

-- Caracterización [Hallazgo]: la BD no valida que REALM_ID ni GROUP_ID existan (no hay FK). La
-- integridad referencial de esas columnas la mantiene la capa JPA, no el esquema.
SAVEPOINT caso;
SELECT pg_temp.sq_case('EX-1.8', 'REALM_ID y GROUP_ID inexistentes se aceptan (el esquema no tiene FK)',
  $q$INSERT INTO org (id, enabled, realm_id, group_id, name, alias) VALUES ('sqt-org-1', true, 'sqt-realm-no-existe', 'sqt-group-no-existe', 'Acme', 'acme')$q$,
  '00000', NULL,
  $q$SELECT count(*)::text FROM realm WHERE id = 'sqt-realm-no-existe'$q$, '0');
ROLLBACK TO SAVEPOINT caso;

ROLLBACK;
SELECT CASE WHEN pg_temp.sq_leftovers() = 0 THEN 'aislamiento: 0 filas de prueba tras el ROLLBACK'
            ELSE 'aislamiento FALLIDO: quedaron filas de prueba' END;
SELECT pg_temp.sq_summary('ORG');
