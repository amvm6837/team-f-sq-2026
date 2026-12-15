# REQ-02 — Tier de datos: tablas `ORG` y `ORG_DOMAIN`

## Objetivo
Probar en el tier de datos el comportamiento que el **esquema de Keycloak** impone por sí mismo (NOT NULL, únicos, llaves foráneas, defaults, longitudes), con fixtures aislados y un oráculo que decida el veredicto, como en el Lab 1 §4.

## Qué se descarta de la versión anterior
- `tests/sql/organization-*.sql` y `run-sql-tests.sh`: se reemplazan. Errores: no tienen oráculo (`SELECT` sin comparación); el runner trata todo "ERROR" como FAIL aunque sea el resultado esperado; los fixtures "válidos" violan el esquema real (`GROUP_ID`, `ALIAS` y `ORG_ID` nulos).
- Los casos ST-1.x y ST-2.x ("habilitar/deshabilitar", "verificar dominio"): la BD no impone ninguna transición de estado, así que esos tests no prueban comportamiento del componente. **Se eliminan del tier de datos.** La técnica de transición de estados o de tabla de decisión se cubre en REQ-03/04/05.

## Contrato (fuente: changelogs Liquibase 25.0.0, 26.0.0 y 26.8.0)
Verificar contra el catálogo de PostgreSQL ya migrado (REQ-01) antes de escribir los tests. Si algo difiere de esta lista, **manda el catálogo** y se anota como hallazgo.
- `ORG`: `ID` PK; NOT NULL en `ENABLED`, `REALM_ID`, `GROUP_ID`, `NAME`, `ALIAS`; `NAME` y `ALIAS` VARCHAR(255), `DESCRIPTION` VARCHAR(4000), `REDIRECT_URL` VARCHAR(2048); únicos `(REALM_ID, NAME)`, `(REALM_ID, ALIAS)`, `(GROUP_ID)`.
- `ORG_DOMAIN`: PK; NOT NULL en `NAME`, `VERIFIED`, `ORG_ID`, `REALM_ID`, `AUTO_REDIRECT` (default `false`); único `(REALM_ID, NAME)`; FK `ORG_ID → ORG.ID`; FK `IDP_ID → IDENTITY_PROVIDER`. Revisar en el changelog o en el catálogo la regla `ON DELETE` de cada FK.
- Determinar también si `ORG.REALM_ID` y `ORG.GROUP_ID` tienen FK hacia `REALM` y `KEYCLOAK_GROUP`, porque eso define qué fixtures previos hacen falta.

## Infraestructura de aserción (diseño, no código)
Equivalente en PL/pgSQL del `assert_equals` / `try_insert` del laboratorio, con un oráculo **más fuerte**: un rechazo se verifica por su **SQLSTATE específico**. Códigos: `23502` not_null_violation, `23505` unique_violation, `23503` foreign_key_violation, `22001` string_data_right_truncation. Así un rechazo por un motivo distinto al esperado da FAIL (lección E2.3).
- Cada caso imprime una línea `PASS <ID> <descripción>` o `FAIL <ID> <descripción>: esperado X, obtenido Y`.
- Un FAIL no detiene la suite. Al final se imprime el resumen y se termina con un código distinto de 0 si hubo al menos un FAIL.
- Cada caso corre en su propia transacción con `ROLLBACK`, o en un savepoint. Ningún caso depende de datos de otro ni de datos previos de la BD.
- Los fixtures (realm, grupo, organización, IdP si aplica) se crean dentro de la transacción con IDs propios del test.

## Casos de prueba
| ID | Componente | Condición | Técnica | Entrada | Resultado esperado |
|---|---|---|---|---|---|
| EP-1.1 | ORG | Fila válida completa | EP (clase válida) | todas las NOT NULL con valores válidos | aceptada; 1 fila |
| EP-1.2 | ORG | Opcionales omitidos | EP | sin `DESCRIPTION` ni `REDIRECT_URL` | aceptada; ambos NULL |
| EX-1.1…1.5 | ORG | Falta un obligatorio | EP (inválida) + excepcional | `NAME`, `ALIAS`, `REALM_ID`, `GROUP_ID`, `ENABLED` = NULL (un caso por columna) | rechazada con `23502` |
| BV-1.1/1.2 | ORG | Longitud de `NAME` | BVA | 255 / 256 caracteres | aceptada / `22001` |
| BV-1.3/1.4 | ORG | Longitud de `REDIRECT_URL` | BVA | 2048 / 2049 | aceptada / `22001` |
| BV-1.5/1.6 | ORG | Longitud de `DESCRIPTION` | BVA | 4000 / 4001 | aceptada / `22001` |
| DT-1.1…1.4 | ORG | Unicidad del nombre | Tabla de decisión (mismo realm × mismo nombre) | segunda org: (sí,sí) (sí,no) (no,sí) (no,no) | solo (sí,sí) se rechaza con `23505` |
| DT-1.5/1.6 | ORG | Unicidad de alias por realm | Tabla de decisión | mismo realm y alias / otro realm y mismo alias | `23505` / aceptada |
| EX-1.6 | ORG | Grupo compartido | Excepcional | dos orgs con el mismo `GROUP_ID` | `23505` |
| EP-2.1 | ORG_DOMAIN | Dominio válido de una org existente | EP | fila completa | aceptada |
| EP-2.2 | ORG_DOMAIN | Default | EP | sin `AUTO_REDIRECT` | aceptada; `AUTO_REDIRECT = false` |
| EX-2.1…2.4 | ORG_DOMAIN | Falta un obligatorio | Excepcional | `NAME`, `VERIFIED`, `ORG_ID`, `REALM_ID` = NULL | `23502` |
| EX-2.5 | ORG_DOMAIN | Org inexistente | Excepcional | `ORG_ID` que no existe | `23503` |
| EX-2.6 | ORG_DOMAIN | IdP inexistente | Excepcional | `IDP_ID` que no existe | `23503` |
| DT-2.1…2.3 | ORG_DOMAIN | Unicidad de dominio por realm | Tabla de decisión | mismo dominio: misma org y realm / otra org del mismo realm / otro realm | `23505` / `23505` / aceptada |
| EX-2.7 | ORG / ORG_DOMAIN | Borrar una org con dominios | Excepcional | `DELETE` de la org | según la regla `ON DELETE` verificada (rechazo `23503` o cascada); el esperado sale del changelog, no se adivina |

Los IDs son propuesta. Al implementar, mantener una sola numeración coherente con el documento (REQ-09).

## Ubicación
- Tests y helpers: `delivery1/tests/sql/` (un archivo de helpers y uno por tabla).
- Ejecución: servicio `sql-tests` de REQ-01.

## Criterios de aceptación
- [x] Todos los casos imprimen PASS contra el esquema real. La salida está en `results/sql-tests.txt`. Resultado: **39/39 PASS** (ORG 22, ORG_DOMAIN 17).
- [x] Al quitar a propósito una restricción (p. ej. `UK_ORG_NAME`) en una BD de prueba, el caso correspondiente da FAIL y la suite termina con un código distinto de 0 (se documenta en REQ-08). Resultado: `FAIL DT-1.1` y exit 1 (`results/sql-tests-fallas-inyectadas.txt`, E-SQL-1); se revirtió y `schema-check` volvió a 25/25.
- [x] Al cambiar el SQLSTATE esperado de un caso por otro, ese caso da FAIL: el oráculo distingue el motivo del rechazo. E-SQL-2: EX-1.1 esperando `23505` da FAIL (obtuvo `23502`). E-SQL-3 va más allá: DT-1.5 esperando `uk_org_name` da FAIL aunque el SQLSTATE `23505` coincide (obtuvo `uk_org_alias`).
- [x] Ejecutar la suite dos veces seguidas da el mismo resultado y no deja filas en `ORG` ni en `ORG_DOMAIN` (repetible y aislada). Las dos corridas dieron líneas PASS/FAIL idénticas (diff vacío), con 0 filas en `org`, `org_domain` e `identity_provider` antes, entre y después (`results/sql-tests.txt`).

## Bitácora
- 2026-11-30 · **Contrato verificado contra el catálogo** antes de escribir los tests:
  - `ORG` no tiene FK en `REALM_ID` ni en `GROUP_ID`, así que no hacen falta fixtures de realm ni de grupo.
  - `FK_ORG_DOMAIN_ORG` es ON DELETE CASCADE y `FK_ORG_DOMAIN_IDP` es ON DELETE SET NULL.
  - La PK de `ORG_DOMAIN` es `(ID, NAME)`.
  - `IDENTITY_PROVIDER` solo exige `INTERNAL_ID` y `ENABLED`, por eso el fixture de IdP es mínimo.
- 2026-11-30 · Se eliminaron `tests/sql/organization-*.sql` y `tests/sql/run-sql-tests.sh` (`git rm`).
  Se crearon `tests/sql/_helpers.sql` (oráculo por SQLSTATE y restricción, contadores en secuencias temporales, resumen con exit ≠ 0), `10-org.sql` y `20-org-domain.sql`.
  `docker/sql-tests/run-sql.sh` ahora omite los `_*.sql` (son includes).
- 2026-11-30 · Primera corrida: **2 defectos del test, no del componente**.
  - (a) `sed` perdió la barra invertida de `\g /dev/null`, y psql reportó un error de sintaxis.
  - (b) El oráculo de EP-1.1 esperaba `true` y `concat_ws` convierte el booleano a `t`. Era un FAIL legítimo de un oráculo mal escrito, el equivalente al E1.3 del laboratorio. Se corrigió con un cast explícito `::text`.
- 2026-11-30 · `docker compose run --rm sql-tests` dos veces seguidas → `RESUMEN ORG: 22 PASS, 0 FAIL`, `RESUMEN ORG_DOMAIN: 17 PASS, 0 FAIL`, exit 0 ambas veces, sin filas residuales (`results/sql-tests.txt`).
- 2026-11-30 · Experimentos de falla (`results/sql-tests-fallas-inyectadas.txt`):
  - E-SQL-1: `DROP CONSTRAINT uk_org_name` → `FAIL DT-1.1`, `RESUMEN ORG: 21 PASS, 1 FAIL`, exit 1. Se revirtió → 22/22.
  - E-SQL-2: copia mutante en la que EX-1.1 espera `23505` → FAIL (obtenido `23502`).
  - E-SQL-3: copia mutante en la que DT-1.5 espera `uk_org_name` → FAIL (obtenido `uk_org_alias`, mismo SQLSTATE).
  - Las copias mutantes se borraron. `schema-check` dio 25/25 al final.
- 2026-11-30 · **Numeración final.** Difiere de la propuesta; el detalle está en `evidence/diseno-REQ-02-03-04.md` §1.3.
  - EX-2.5 = AUTO_REDIRECT NULL explícito, EX-2.6 = org inexistente, EX-2.7 = IdP inexistente, EX-2.8 = borrado en cascada.
  - Casos nuevos: BV-2.1/2.2, EX-1.7 (PK), EX-1.8 (sin FK de realm/grupo, **hallazgo H-D1**), EX-2.9 (ON DELETE SET NULL) y EX-2.10 (realm del dominio ≠ realm de la org, **hallazgo H-D2**).
- **Pendiente (REQ-08):** demostrar por separado que cada uno de los 39 casos puede ponerse en rojo. Hoy está demostrado para DT-1.1, EX-1.1 y DT-1.5.
