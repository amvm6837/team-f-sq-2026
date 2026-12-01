# FX-3: DT-1.1 sin oráculo (el estímulo se ejecuta pero nada se compara)
REEMPLAZOS = [
    ("SELECT pg_temp.sq_case('DT-1.1', 'mismo realm y mismo nombre se rechaza por UK_ORG_NAME',\n  $q$INSERT INTO org (id, enabled, realm_id, group_id, name, alias) VALUES ('sqt-org-2', true, 'sqt-realm-a', 'sqt-group-2', 'Acme', 'acme-2')$q$,\n  '23505', 'uk_org_name');",
     "INSERT INTO org (id, enabled, realm_id, group_id, name, alias) VALUES ('sqt-org-2', true, 'sqt-realm-a', 'sqt-group-2', 'Acme', 'acme-2');\nSELECT 'DT-1.1 (SIN ORACULO) orgs llamadas Acme en sqt-realm-a: ' || count(*) FROM org WHERE realm_id = 'sqt-realm-a' AND name = 'Acme';"),
]
