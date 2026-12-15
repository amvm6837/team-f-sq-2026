-- Suite de datos: tabla ORG_DOMAIN (REQ-02).
-- Contrato (changelogs 25.0.0-org y 26.8.0-org-domain-*; verificado en results/schema-check.txt):
--   PK (ID, NAME); NOT NULL en ID, NAME, VERIFIED, ORG_ID, REALM_ID, AUTO_REDIRECT (default false);
--   NAME VARCHAR(255); UK_ORG_DOMAIN_REALM_NAME (REALM_ID, NAME);
--   FK_ORG_DOMAIN_ORG  ORG_ID -> ORG.ID ON DELETE CASCADE;
--   FK_ORG_DOMAIN_IDP  IDP_ID -> IDENTITY_PROVIDER.INTERNAL_ID ON DELETE SET NULL.
-- Aislamiento: una transacción con ROLLBACK final; cada caso entre SAVEPOINT y ROLLBACK TO SAVEPOINT.
\ir _helpers.sql

-- Fixture común: org A1 y A2 en el realm A, org B1 en el realm B, IdP 'sqt-idp-1'.
CREATE FUNCTION pg_temp.sq_fixture() RETURNS void LANGUAGE sql AS $$
  SELECT pg_temp.sq_new_org('sqt-org-a1', 'sqt-realm-a', 'sqt-group-a1', 'Acme',   'acme');
  SELECT pg_temp.sq_new_org('sqt-org-a2', 'sqt-realm-a', 'sqt-group-a2', 'Globex', 'globex');
  SELECT pg_temp.sq_new_org('sqt-org-b1', 'sqt-realm-b', 'sqt-group-b1', 'Acme',   'acme');
  SELECT pg_temp.sq_new_idp('sqt-idp-1', 'sqt-broker');
$$;

\echo '== Suite ORG_DOMAIN'
BEGIN;

-- ---------- Partición de equivalencia: clases válidas ----------
SAVEPOINT caso;
SELECT pg_temp.sq_fixture() \g /dev/null
SELECT pg_temp.sq_case('EP-2.1', 'dominio completo de una org existente (con IdP vinculado) se acepta tal cual',
  $q$INSERT INTO org_domain (id, name, verified, org_id, realm_id, idp_id, auto_redirect)
     VALUES ('sqt-dom-1', 'acme.com', true, 'sqt-org-a1', 'sqt-realm-a', 'sqt-idp-1', true)$q$,
  '00000', NULL,
  $q$SELECT string_agg(concat_ws('|', name, verified::text, org_id, realm_id, idp_id, auto_redirect::text), ';') FROM org_domain WHERE id = 'sqt-dom-1'$q$,
  'acme.com|true|sqt-org-a1|sqt-realm-a|sqt-idp-1|true');
ROLLBACK TO SAVEPOINT caso;

SAVEPOINT caso;
SELECT pg_temp.sq_fixture() \g /dev/null
SELECT pg_temp.sq_case('EP-2.2', 'sin AUTO_REDIRECT ni IDP_ID se acepta; AUTO_REDIRECT toma el default false',
  $q$INSERT INTO org_domain (id, name, verified, org_id, realm_id) VALUES ('sqt-dom-1', 'acme.com', false, 'sqt-org-a1', 'sqt-realm-a')$q$,
  '00000', NULL,
  $q$SELECT concat_ws('|', auto_redirect::text, coalesce(idp_id, 'NULL')) FROM org_domain WHERE id = 'sqt-dom-1'$q$,
  'false|NULL');
ROLLBACK TO SAVEPOINT caso;

-- ---------- Análisis de valores límite: longitud de NAME ----------
SAVEPOINT caso;
SELECT pg_temp.sq_fixture() \g /dev/null
SELECT pg_temp.sq_case('BV-2.1', 'NAME de 255 caracteres (límite) se acepta completo',
  $q$INSERT INTO org_domain (id, name, verified, org_id, realm_id) VALUES ('sqt-dom-1', repeat('d', 251) || '.com', false, 'sqt-org-a1', 'sqt-realm-a')$q$,
  '00000', NULL,
  $q$SELECT length(name)::text FROM org_domain WHERE id = 'sqt-dom-1'$q$, '255');
ROLLBACK TO SAVEPOINT caso;

SAVEPOINT caso;
SELECT pg_temp.sq_fixture() \g /dev/null
SELECT pg_temp.sq_case('BV-2.2', 'NAME de 256 caracteres (límite+1) se rechaza',
  $q$INSERT INTO org_domain (id, name, verified, org_id, realm_id) VALUES ('sqt-dom-1', repeat('d', 252) || '.com', false, 'sqt-org-a1', 'sqt-realm-a')$q$,
  '22001');
ROLLBACK TO SAVEPOINT caso;

-- ---------- Obligatorios ausentes ----------
SAVEPOINT caso;
SELECT pg_temp.sq_fixture() \g /dev/null
SELECT pg_temp.sq_case('EX-2.1', 'NAME NULL se rechaza por NOT NULL',
  $q$INSERT INTO org_domain (id, name, verified, org_id, realm_id) VALUES ('sqt-dom-1', NULL, false, 'sqt-org-a1', 'sqt-realm-a')$q$,
  '23502');
ROLLBACK TO SAVEPOINT caso;

SAVEPOINT caso;
SELECT pg_temp.sq_fixture() \g /dev/null
SELECT pg_temp.sq_case('EX-2.2', 'VERIFIED NULL se rechaza por NOT NULL',
  $q$INSERT INTO org_domain (id, name, verified, org_id, realm_id) VALUES ('sqt-dom-1', 'acme.com', NULL, 'sqt-org-a1', 'sqt-realm-a')$q$,
  '23502');
ROLLBACK TO SAVEPOINT caso;

SAVEPOINT caso;
SELECT pg_temp.sq_fixture() \g /dev/null
SELECT pg_temp.sq_case('EX-2.3', 'ORG_ID NULL se rechaza por NOT NULL (antes que por la FK)',
  $q$INSERT INTO org_domain (id, name, verified, org_id, realm_id) VALUES ('sqt-dom-1', 'acme.com', false, NULL, 'sqt-realm-a')$q$,
  '23502');
ROLLBACK TO SAVEPOINT caso;

SAVEPOINT caso;
SELECT pg_temp.sq_fixture() \g /dev/null
SELECT pg_temp.sq_case('EX-2.4', 'REALM_ID NULL se rechaza por NOT NULL',
  $q$INSERT INTO org_domain (id, name, verified, org_id, realm_id) VALUES ('sqt-dom-1', 'acme.com', false, 'sqt-org-a1', NULL)$q$,
  '23502');
ROLLBACK TO SAVEPOINT caso;

SAVEPOINT caso;
SELECT pg_temp.sq_fixture() \g /dev/null
SELECT pg_temp.sq_case('EX-2.5', 'AUTO_REDIRECT NULL explícito se rechaza (el default solo aplica si se omite)',
  $q$INSERT INTO org_domain (id, name, verified, org_id, realm_id, auto_redirect) VALUES ('sqt-dom-1', 'acme.com', false, 'sqt-org-a1', 'sqt-realm-a', NULL)$q$,
  '23502');
ROLLBACK TO SAVEPOINT caso;

-- ---------- Integridad referencial ----------
SAVEPOINT caso;
SELECT pg_temp.sq_fixture() \g /dev/null
SELECT pg_temp.sq_case('EX-2.6', 'ORG_ID de una org inexistente se rechaza por FK_ORG_DOMAIN_ORG',
  $q$INSERT INTO org_domain (id, name, verified, org_id, realm_id) VALUES ('sqt-dom-1', 'acme.com', false, 'sqt-org-no-existe', 'sqt-realm-a')$q$,
  '23503', 'fk_org_domain_org');
ROLLBACK TO SAVEPOINT caso;

SAVEPOINT caso;
SELECT pg_temp.sq_fixture() \g /dev/null
SELECT pg_temp.sq_case('EX-2.7', 'IDP_ID de un IdP inexistente se rechaza por FK_ORG_DOMAIN_IDP',
  $q$INSERT INTO org_domain (id, name, verified, org_id, realm_id, idp_id) VALUES ('sqt-dom-1', 'acme.com', false, 'sqt-org-a1', 'sqt-realm-a', 'sqt-idp-no-existe')$q$,
  '23503', 'fk_org_domain_idp');
ROLLBACK TO SAVEPOINT caso;

-- ---------- Tabla de decisión: unicidad del dominio por realm ----------
-- Fixture: 'acme.com' ya registrado para la org A1 del realm A. El segundo dominio tiene otro ID,
-- de modo que la PK (ID, NAME) no puede ser la que dispare.
SAVEPOINT caso;
SELECT pg_temp.sq_fixture() \g /dev/null
INSERT INTO org_domain (id, name, verified, org_id, realm_id) VALUES ('sqt-dom-1', 'acme.com', false, 'sqt-org-a1', 'sqt-realm-a');
SELECT pg_temp.sq_case('DT-2.1', 'mismo dominio, misma org y mismo realm se rechaza por UK_ORG_DOMAIN_REALM_NAME',
  $q$INSERT INTO org_domain (id, name, verified, org_id, realm_id) VALUES ('sqt-dom-2', 'acme.com', true, 'sqt-org-a1', 'sqt-realm-a')$q$,
  '23505', 'uk_org_domain_realm_name');
ROLLBACK TO SAVEPOINT caso;

SAVEPOINT caso;
SELECT pg_temp.sq_fixture() \g /dev/null
INSERT INTO org_domain (id, name, verified, org_id, realm_id) VALUES ('sqt-dom-1', 'acme.com', false, 'sqt-org-a1', 'sqt-realm-a');
SELECT pg_temp.sq_case('DT-2.2', 'mismo dominio en otra org del mismo realm se rechaza por UK_ORG_DOMAIN_REALM_NAME',
  $q$INSERT INTO org_domain (id, name, verified, org_id, realm_id) VALUES ('sqt-dom-2', 'acme.com', false, 'sqt-org-a2', 'sqt-realm-a')$q$,
  '23505', 'uk_org_domain_realm_name');
ROLLBACK TO SAVEPOINT caso;

SAVEPOINT caso;
SELECT pg_temp.sq_fixture() \g /dev/null
INSERT INTO org_domain (id, name, verified, org_id, realm_id) VALUES ('sqt-dom-1', 'acme.com', false, 'sqt-org-a1', 'sqt-realm-a');
SELECT pg_temp.sq_case('DT-2.3', 'mismo dominio en una org de otro realm se acepta',
  $q$INSERT INTO org_domain (id, name, verified, org_id, realm_id) VALUES ('sqt-dom-2', 'acme.com', false, 'sqt-org-b1', 'sqt-realm-b')$q$,
  '00000', NULL,
  $q$SELECT count(*)::text FROM org_domain WHERE name = 'acme.com' AND id LIKE 'sqt-%'$q$, '2');
ROLLBACK TO SAVEPOINT caso;

-- ---------- Reglas ON DELETE (esperado tomado del changelog 26.8.0, no adivinado) ----------
SAVEPOINT caso;
SELECT pg_temp.sq_fixture() \g /dev/null
INSERT INTO org_domain (id, name, verified, org_id, realm_id) VALUES ('sqt-dom-1', 'acme.com', true,  'sqt-org-a1', 'sqt-realm-a');
INSERT INTO org_domain (id, name, verified, org_id, realm_id) VALUES ('sqt-dom-2', 'acme.org', false, 'sqt-org-a1', 'sqt-realm-a');
INSERT INTO org_domain (id, name, verified, org_id, realm_id) VALUES ('sqt-dom-3', 'globex.com', false, 'sqt-org-a2', 'sqt-realm-a');
SELECT pg_temp.sq_case('EX-2.8', 'borrar una org con 2 dominios se acepta y borra en cascada solo sus dominios (ON DELETE CASCADE)',
  $q$DELETE FROM org WHERE id = 'sqt-org-a1'$q$,
  '00000', NULL,
  $q$SELECT string_agg(id, ',' ORDER BY id) FROM org_domain WHERE id LIKE 'sqt-%'$q$, 'sqt-dom-3');
ROLLBACK TO SAVEPOINT caso;

SAVEPOINT caso;
SELECT pg_temp.sq_fixture() \g /dev/null
INSERT INTO org_domain (id, name, verified, org_id, realm_id, idp_id) VALUES ('sqt-dom-1', 'acme.com', true, 'sqt-org-a1', 'sqt-realm-a', 'sqt-idp-1');
SELECT pg_temp.sq_case('EX-2.9', 'borrar el IdP vinculado se acepta; el dominio se conserva con IDP_ID NULL (ON DELETE SET NULL)',
  $q$DELETE FROM identity_provider WHERE internal_id = 'sqt-idp-1'$q$,
  '00000', NULL,
  $q$SELECT concat_ws('|', count(*), count(idp_id)) FROM org_domain WHERE id = 'sqt-dom-1'$q$, '1|0');
ROLLBACK TO SAVEPOINT caso;

-- Caracterización [Hallazgo]: el esquema no exige que ORG_DOMAIN.REALM_ID coincida con el REALM_ID de
-- su org. Esa coherencia la mantiene la capa JPA (JpaUpdate26_8_0_PopulateOrgDomainRealmId / modelo).
SAVEPOINT caso;
SELECT pg_temp.sq_fixture() \g /dev/null
SELECT pg_temp.sq_case('EX-2.10', 'REALM_ID del dominio distinto del de su org se acepta (no hay restricción de coherencia)',
  $q$INSERT INTO org_domain (id, name, verified, org_id, realm_id) VALUES ('sqt-dom-1', 'acme.com', false, 'sqt-org-a1', 'sqt-realm-b')$q$,
  '00000', NULL,
  $q$SELECT (d.realm_id <> o.realm_id)::text FROM org_domain d JOIN org o ON o.id = d.org_id WHERE d.id = 'sqt-dom-1'$q$, 'true');
ROLLBACK TO SAVEPOINT caso;

-- ---------- PK compuesta (ID, NAME) (agregados en REQ-07 al medir la cobertura de restricciones) ----------
-- El segundo dominio va en OTRO realm para que UK_ORG_DOMAIN_REALM_NAME no pueda ser la que dispare.
SAVEPOINT caso;
SELECT pg_temp.sq_fixture() \g /dev/null
INSERT INTO org_domain (id, name, verified, org_id, realm_id) VALUES ('sqt-dom-1', 'acme.com', false, 'sqt-org-a1', 'sqt-realm-a');
SELECT pg_temp.sq_case('EX-2.11', 'mismo ID y mismo NAME (en otro realm) se rechaza por la PK (ID, NAME)',
  $q$INSERT INTO org_domain (id, name, verified, org_id, realm_id) VALUES ('sqt-dom-1', 'acme.com', false, 'sqt-org-b1', 'sqt-realm-b')$q$,
  '23505', 'ORG_DOMAIN_pkey');
ROLLBACK TO SAVEPOINT caso;

SAVEPOINT caso;
SELECT pg_temp.sq_fixture() \g /dev/null
INSERT INTO org_domain (id, name, verified, org_id, realm_id) VALUES ('sqt-dom-1', 'acme.com', false, 'sqt-org-a1', 'sqt-realm-a');
SELECT pg_temp.sq_case('EX-2.12', 'mismo ID con otro NAME se acepta (la PK es compuesta, no solo ID) [caracterización]',
  $q$INSERT INTO org_domain (id, name, verified, org_id, realm_id) VALUES ('sqt-dom-1', 'acme.org', false, 'sqt-org-a1', 'sqt-realm-a')$q$,
  '00000', NULL,
  $q$SELECT count(*)::text FROM org_domain WHERE id = 'sqt-dom-1'$q$, '2');
ROLLBACK TO SAVEPOINT caso;

SAVEPOINT caso;
SELECT pg_temp.sq_fixture() \g /dev/null
SELECT pg_temp.sq_case('EX-2.13', 'ID NULL se rechaza por NOT NULL',
  $q$INSERT INTO org_domain (id, name, verified, org_id, realm_id) VALUES (NULL, 'acme.com', false, 'sqt-org-a1', 'sqt-realm-a')$q$,
  '23502');
ROLLBACK TO SAVEPOINT caso;

ROLLBACK;
SELECT CASE WHEN pg_temp.sq_leftovers() = 0 THEN 'aislamiento: 0 filas de prueba tras el ROLLBACK'
            ELSE 'aislamiento FALLIDO: quedaron filas de prueba' END;
SELECT pg_temp.sq_summary('ORG_DOMAIN');
