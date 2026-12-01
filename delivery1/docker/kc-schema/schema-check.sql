-- schema-check (REQ-01): compara el catálogo de PostgreSQL migrado por Keycloak con las
-- restricciones de ORG y ORG_DOMAIN que declaran los changelogs Liquibase LOCALES
-- (keycloak/model/jpa/src/main/resources/META-INF/jpa-changelog-{25.0.0,26.0.0,26.8.0}.xml).
-- Cada expectativa imprime PASS/FAIL; si alguna falla, el script termina con error (exit != 0).
\pset footer off
\echo '=== 1. Changesets de ORG/ORG_DOMAIN registrados en DATABASECHANGELOG ==='
SELECT id, filename, exectype
FROM databasechangelog
WHERE id IN ('25.0.0-org', '26.0.0-org-alias', '26.0.0-org-indexes', '26.0.0-33201-org-redirect-url',
             '26.8.0-org-domain-add-realm-id', '26.8.0-org-domain-realm-id-not-null',
             '26.8.0-org-domain-add-idp-columns', '26.8.0-org-domain-add-org-fk', '26.8.0-org-domain-add-idp-fk')
ORDER BY orderexecuted;

\echo '=== 2. Columnas ==='
SELECT table_name, column_name, data_type, character_maximum_length AS len, is_nullable, column_default
FROM information_schema.columns
WHERE table_schema = 'public' AND table_name IN ('org', 'org_domain')
ORDER BY table_name, ordinal_position;

\echo '=== 3. Restricciones ==='
SELECT conrelid::regclass AS tabla, conname, contype, pg_get_constraintdef(oid) AS definicion
FROM pg_constraint
WHERE conrelid IN ('public.org'::regclass, 'public.org_domain'::regclass)
ORDER BY 1, 2;

\echo '=== 4. Índices ==='
SELECT tablename, indexname, indexdef FROM pg_indexes
WHERE schemaname = 'public' AND tablename IN ('org', 'org_domain') ORDER BY 1, 2;

\echo '=== 5. Verificación contra el contrato de datos (fuente: changelogs locales) ==='
CREATE TEMP TABLE sc_result(n serial, label text, ok boolean);

CREATE FUNCTION pg_temp.not_null(t text, c text) RETURNS boolean LANGUAGE sql AS $$
  SELECT coalesce((SELECT is_nullable = 'NO' FROM information_schema.columns
                   WHERE table_schema = 'public' AND table_name = t AND column_name = c), false) $$;
CREATE FUNCTION pg_temp.nullable(t text, c text) RETURNS boolean LANGUAGE sql AS $$
  SELECT coalesce((SELECT is_nullable = 'YES' FROM information_schema.columns
                   WHERE table_schema = 'public' AND table_name = t AND column_name = c), false) $$;
CREATE FUNCTION pg_temp.con(t text, typ "char", def text) RETURNS boolean LANGUAGE sql AS $$
  SELECT EXISTS (SELECT 1 FROM pg_constraint
                 WHERE conrelid = ('public.' || t)::regclass AND contype = typ
                   AND pg_get_constraintdef(oid) = def) $$;
CREATE FUNCTION pg_temp.con_named(t text, n text, typ "char", def text) RETURNS boolean LANGUAGE sql AS $$
  SELECT EXISTS (SELECT 1 FROM pg_constraint
                 WHERE conrelid = ('public.' || t)::regclass AND conname = n AND contype = typ
                   AND pg_get_constraintdef(oid) = def) $$;

INSERT INTO sc_result(label, ok) VALUES
 -- ORG (25.0.0-org, 26.0.0-org-alias, 26.0.0-33201-org-redirect-url)
 ('ORG: PK (ID)',                                   pg_temp.con('org', 'p', 'PRIMARY KEY (id)')),
 ('ORG.ID NOT NULL',                                pg_temp.not_null('org', 'id')),
 ('ORG.ENABLED NOT NULL',                           pg_temp.not_null('org', 'enabled')),
 ('ORG.REALM_ID NOT NULL',                          pg_temp.not_null('org', 'realm_id')),
 ('ORG.GROUP_ID NOT NULL',                          pg_temp.not_null('org', 'group_id')),
 ('ORG.NAME NOT NULL',                              pg_temp.not_null('org', 'name')),
 ('ORG.ALIAS NOT NULL',                             pg_temp.not_null('org', 'alias')),
 ('ORG.DESCRIPTION nullable',                       pg_temp.nullable('org', 'description')),
 ('ORG.REDIRECT_URL nullable',                      pg_temp.nullable('org', 'redirect_url')),
 ('ORG: UK_ORG_NAME (REALM_ID, NAME)',              pg_temp.con_named('org', 'uk_org_name', 'u', 'UNIQUE (realm_id, name)')),
 ('ORG: UK_ORG_ALIAS (REALM_ID, ALIAS)',            pg_temp.con_named('org', 'uk_org_alias', 'u', 'UNIQUE (realm_id, alias)')),
 ('ORG: UK_ORG_GROUP (GROUP_ID)',                   pg_temp.con_named('org', 'uk_org_group', 'u', 'UNIQUE (group_id)')),
 -- ORG_DOMAIN (25.0.0-org, 26.8.0-org-domain-*)
 ('ORG_DOMAIN: PK (ID, NAME)',                      pg_temp.con('org_domain', 'p', 'PRIMARY KEY (id, name)')),
 ('ORG_DOMAIN.ID NOT NULL',                         pg_temp.not_null('org_domain', 'id')),
 ('ORG_DOMAIN.NAME NOT NULL',                       pg_temp.not_null('org_domain', 'name')),
 ('ORG_DOMAIN.VERIFIED NOT NULL',                   pg_temp.not_null('org_domain', 'verified')),
 ('ORG_DOMAIN.ORG_ID NOT NULL',                     pg_temp.not_null('org_domain', 'org_id')),
 ('ORG_DOMAIN.REALM_ID NOT NULL',                   pg_temp.not_null('org_domain', 'realm_id')),
 ('ORG_DOMAIN.AUTO_REDIRECT NOT NULL',              pg_temp.not_null('org_domain', 'auto_redirect')),
 ('ORG_DOMAIN.AUTO_REDIRECT DEFAULT false',
     (SELECT column_default = 'false' FROM information_schema.columns
      WHERE table_schema = 'public' AND table_name = 'org_domain' AND column_name = 'auto_redirect')),
 ('ORG_DOMAIN.IDP_ID nullable',                     pg_temp.nullable('org_domain', 'idp_id')),
 ('ORG_DOMAIN: UK_ORG_DOMAIN_REALM_NAME (REALM_ID, NAME)',
     pg_temp.con_named('org_domain', 'uk_org_domain_realm_name', 'u', 'UNIQUE (realm_id, name)')),
 ('ORG_DOMAIN: FK_ORG_DOMAIN_ORG ORG_ID -> ORG.ID ON DELETE CASCADE',
     pg_temp.con_named('org_domain', 'fk_org_domain_org', 'f', 'FOREIGN KEY (org_id) REFERENCES org(id) ON DELETE CASCADE')),
 ('ORG_DOMAIN: FK_ORG_DOMAIN_IDP IDP_ID -> IDENTITY_PROVIDER.INTERNAL_ID ON DELETE SET NULL',
     pg_temp.con_named('org_domain', 'fk_org_domain_idp', 'f', 'FOREIGN KEY (idp_id) REFERENCES identity_provider(internal_id) ON DELETE SET NULL')),
 -- Todos los changesets que definen ORG/ORG_DOMAIN se ejecutaron (no quedaron MARK_RAN por precondición)
 ('Changesets ORG/ORG_DOMAIN ejecutados (9 de 9, EXECTYPE=EXECUTED)',
     (SELECT count(*) = 9 FROM databasechangelog
      WHERE exectype = 'EXECUTED' AND id IN ('25.0.0-org', '26.0.0-org-alias', '26.0.0-org-indexes', '26.0.0-33201-org-redirect-url',
             '26.8.0-org-domain-add-realm-id', '26.8.0-org-domain-realm-id-not-null',
             '26.8.0-org-domain-add-idp-columns', '26.8.0-org-domain-add-org-fk', '26.8.0-org-domain-add-idp-fk')));

SELECT CASE WHEN ok THEN 'PASS' ELSE 'FAIL' END AS veredicto, label FROM sc_result ORDER BY n;

DO $$
DECLARE total int; fallas int;
BEGIN
  SELECT count(*), count(*) FILTER (WHERE ok IS NOT TRUE) INTO total, fallas FROM sc_result;
  IF fallas > 0 THEN
    RAISE EXCEPTION 'SCHEMA-CHECK FAIL: % de % expectativas no se cumplen', fallas, total;
  END IF;
  RAISE NOTICE 'SCHEMA-CHECK PASS: % de % expectativas se cumplen', total, total;
END $$;
