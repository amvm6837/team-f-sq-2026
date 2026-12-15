# CLAUDE.md — Delivery 1 (Verificación a nivel de componente) · Equipo F · Software Quality 2026-II

## Contexto
- Curso: Software Quality (SQ_2026ii), prof. Jeisson Andrés Vergara Vargas.
- Referencias obligatorias (leerlas antes de tocar nada):
  - `docs/[SQ_2026ii] - Laboratory 1.pdf` — el **modelo a imitar**: contrato → test (fixture, estímulo, oráculo, teardown) → veredicto → "romper algo a propósito".
  - `docs/[SQ_2026ii] - Project Delivery 1.pdf` — requisitos 3.1–3.6 y estructura del documento (secciones 1–9).
- Sistema bajo prueba: Keycloak (`../keycloak`, versión `999.0.0-SNAPSHOT`, **sin `.git`**; equivale a github.com/keycloak/keycloak `main@d22c7c587818ecf3517c349e9efa199b24623bbe`, ver `results/version-bajo-prueba.md`).
- Nota obtenida: 2.0/5. Feedback: las pruebas no se ejecutaron, faltó claridad en objetivo y alcance, no se evidenció ejecución completa ni aislamiento.

## Reglas para trabajar en esta carpeta
1. **Nada se reporta sin haberse ejecutado.** Cobertura, mutation score y veredictos salen de una corrida real cuya salida se guarda en `results/`. Prohibido escribir "would be collected", "~line N" o tablas de mutantes inventadas.
2. **Cada test debe poder fallar.** Antes de dar un test por bueno, se inyecta la falla que su contrato prohíbe y se comprueba que el test se pone en rojo (como E1.1, E2.1, E3.1 del laboratorio). Ese experimento se documenta.
3. **Todo test tiene oráculo.** Nada de `assertNotNull(resource)`, `SELECT` sin comparación ni `echo`. En SQL: procedimiento `assert_equals` que lanza error. En Java: `assertEquals`/`assertThrows`/`verify` con valores concretos. En UI: `expect` sobre lo que ve el usuario.
4. **Aislamiento real.** Cada dependencia → doble (stub/mock/fake) declarado en la sección 6 con la suposición que hace sobre la dependencia real. SQL: transacción + `ROLLBACK`. Java: Mockito (incl. `mockStatic` para `Organizations.*`). UI: `vi.mock` del cliente admin + wrappers de router/i18n/form.
5. **Los tests viven donde compilan.** Java dentro del módulo Maven de Keycloak y en el **mismo paquete** que la clase (p. ej. `doValidate` es `protected`). UI dentro de `js/apps/admin-ui` (que ya usa vitest). Los archivos de `delivery1/tests` son la copia entregable / se enlazan, no la ubicación de ejecución.
6. **Un solo comando** ejecuta las suites (una por tier), reporta veredicto **por test** y devuelve exit code ≠ 0 si algo falla. Nunca un tier simulado con `echo`.
7. Cada test lleva el ID de su caso (EP-x.y, ST-x.y, DT-x.y, EX-x.y) en nombre o `@DisplayName`, y el ID coincide con la tabla de diseño del documento.
8. Contratos: cada pre/postcondición indica su fuente (doc, requisito, comentario, código). Lo que sale solo del código se marca **[Suposición]**.
9. Idioma del documento entregable: español (mantener `team-F-p1-es.md` como fuente; `-en` se regenera al final si se necesita).

## Componentes seleccionados (ubicación real)
| Tier | Componente | Archivo |
|---|---|---|
| Datos | Tabla `ORG` | `keycloak/model/jpa/src/main/resources/META-INF/jpa-changelog-25.0.0.xml`, `26.0.0`, `26.8.0` |
| Datos | Tabla `ORG_DOMAIN` | mismos changelogs (26.8.0 añade `REALM_ID`, `IDP_ID`, `AUTO_REDIRECT`, FKs) |
| Lógica | `OrganizationMemberValidator` | `keycloak/services/src/main/java/org/keycloak/organization/validator/OrganizationMemberValidator.java` |
| API | `OrganizationResource` | `keycloak/services/src/main/java/org/keycloak/organization/admin/resource/OrganizationResource.java` |
| API | `OrganizationsResource` | mismo paquete |
| UI | `DetailOrganization` | `keycloak/js/apps/admin-ui/src/organizations/DetailOrganization.tsx` |

Restricciones reales del esquema (fuente: changelogs Liquibase) — son el contrato de datos:
- `ORG`: `ID` PK; `ENABLED`, `REALM_ID`, `GROUP_ID`, `NAME`, `ALIAS` NOT NULL; únicos `UK_ORG_NAME (REALM_ID, NAME)`, `UK_ORG_ALIAS (REALM_ID, ALIAS)`, `UK_ORG_GROUP (GROUP_ID)`.
- `ORG_DOMAIN`: PK compuesta `(ID, NAME)`; `ID`, `NAME`, `VERIFIED`, `ORG_ID`, `REALM_ID`, `AUTO_REDIRECT` (default false) NOT NULL; único `UK_ORG_DOMAIN_REALM_NAME (REALM_ID, NAME)`; FK `ORG_ID → ORG.ID`, FK `IDP_ID → IDENTITY_PROVIDER`.

## Diagnóstico de la entrega original (por qué todo salía verde)
1. `tests/run-all-tests.sh`: los tiers Logic, UI y API son `echo '...'` → siempre exit 0 → siempre "PASS". **Esta es la causa directa de que la falla inducida en la sustentación no se viera.**
2. `tests/sql/run-sql-tests.sh`: marca FAIL ante cualquier "ERROR" en la salida, pero la mitad de los casos *esperan* un ERROR → la suite no puede pasar nunca. No hay BD aprovisionada (psql contra localhost sin esquema), ni oráculo (`SELECT` sin comparación).
3. SQL contra el esquema real: los casos "válidos" (EX-1.3, ST-1.1, ST-1.2) insertan `GROUP_ID`/`ALIAS` nulos y ST-2.1/ST-2.3 insertan `ORG_ID` nulo → fallarían por NOT NULL/FK. Las reglas con comportamiento propio (únicos, FK) no se prueban.
4. `OrganizationMemberValidatorTest`: paquete `org.keycloak.sq.logic` sin imports → no compila; `doValidate` es protected; el código castea a `UserProfileAttributeValidationContext` (el mock de `ValidationContext` daría `ClassCastException`); `Organizations.resolveOrganization` es estático y no se mockea; DT-3.3/3.4/3.5/3.6 tienen el mismo arranque y esperan resultados opuestos.
5. `OrganizationResourceTest`: falta `import static ...Mockito.when`; `requireView` es `void` (`thenReturn(true)` no compila); `auth.orgs()` en un mock devuelve null → NPE; `get()` **no** verifica permisos ni devuelve 404 (eso ocurre en `OrganizationsResource.get(id)`), así que DT-4.2/4.3 se diseñaron sobre un contrato equivocado; los asserts son `assertNotNull`.
6. `DetailOrganization.test.tsx`: importa `./DetailOrganization` y mockea `../admin-client` / `../useFetch` con rutas que no existen desde `delivery1/tests/ui`; no hay `package.json`/config de vitest; el componente necesita router, i18n y providers que no se envuelven.
7. Evidencia: `branch-coverage.md` describe cobertura hipotética; `mutation-testing.md` reporta mutantes "~line 32" y mutaciones sobre código que no existe (p. ej. `Response.ok → notFound` en `get()`). Ninguna proviene de JaCoCo/PIT/Stryker reales.
8. Documento: no explica objetivo/alcance, ni el comando real, ni evidencia de ejecución; no hay URL+commit de la versión bajo prueba.

## Plan de reparación (orden)
Especificación detallada de cada paso en `requirements/` (ver `requirements/README.md`). Decisión: se usa la copia local de Keycloak tal como está.
- [x] 0. Fijar versión: URL del repo de Keycloak + tag/commit; documentarlo en la sección 2. → upstream `main@d22c7c58` (ver `results/version-bajo-prueba.md`).
- [x] 1. Entorno: `delivery1/docker-compose.yml` con un servicio por tier (postgres + esquema real de Keycloak; maven/jdk; node), siguiendo el patrón del laboratorio.
- [x] 2. Datos: (39/39, `results/sql-tests.txt`) reescribir SQL con `assert_equals`/`try_insert` (estilo lab), fixtures válidos (realm, group, org) y casos de NOT NULL, únicos, FK, default de `AUTO_REDIRECT`.
- [x] 3. Lógica: (24/24; cobertura → REQ-07) reescribir `OrganizationMemberValidatorTest` en `org.keycloak.organization.validator` con doubles correctos y tabla de decisión real (org nula / no miembro / IDP_REVIEW / managed / unmanaged / email en blanco / formato inválido / dominio coincide / no coincide).
- [x] 4. API: (32/32, sin red) rehacer el contrato de `OrganizationResource`/`OrganizationsResource` desde el código (permisos en `auth.orgs()`, 404 en `get(id)`, 409 por nombre duplicado en `update`, 400 por URL inválida, 204 en delete) y sus tests.
- [x] 5. UI: (12/12) test de `DetailOrganization` dentro de `js/apps/admin-ui` con los mocks/wrappers que usa el propio proyecto.
- [x] 6. Runner único (`run-tests.ps1`, 114/114) con veredicto por test y exit code real; guardar salida en `results/`.
- [x] 7. Cobertura real (ver `evidence/adecuacion-REQ-07.md`) (JaCoCo, `vitest --coverage`) y mutación real (PIT para validador y resource; opcional Stryker UI). Analizar sobrevivientes y fortalecer tests.
- [x] 8. Experimentos de "romper a propósito" por componente (demo para sustentar). → FX-1…FX-15 CONFIRMADOS; 114/114 casos con rojo demostrado; `SUSTENTACION.md` (demo de 3 min 22 s).
- [x] 9. Reescribir `evidence/team-F-p1-es.md` con objetivo, alcance, resultados reales y hallazgos; exportar PDF `team-F-p1`. → `delivery1/team-F-p1.pdf`. **Pendiente: completar los nombres en §1** y que otro integrante repita el comando siguiendo el README.
