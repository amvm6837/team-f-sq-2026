# Adecuación medida: cobertura y mutación (REQ-07)

Todo número de este archivo sale de un reporte de `../results/`; la fuente se indica en cada tabla.
Reemplaza `_obsoleto/branch-coverage.md` y `_obsoleto/mutation-testing.md`, cuyos datos no provenían de ninguna ejecución.
Fecha de medición: 2026-11-30.
Versión bajo prueba: upstream `d22c7c58` (ver `../results/version-bajo-prueba.md`).

## 0. Cómo se reproduce

Todos los comandos se ejecutan desde `delivery1/`.
En Git Bash, anteponga `MSYS_NO_PATHCONV=1` a los comandos que pasan rutas `/results/...`.

| Medición | Comando | Reporte |
|---|---|---|
| JaCoCo (lógica + API) | `docker compose run --rm java-tests test 'OrganizationMemberValidatorTest,OrganizationsResourceTest,OrganizationResourceTest' -Psq-adecuacion` | `keycloak/services/target/site/jacoco/`, copiado a `results/jacoco-{antes,despues}/` |
| PIT (lógica + API) | `docker compose run --rm java-tests mvn -pl services -Psq-adecuacion test-compile org.pitest:pitest-maven:mutationCoverage` | `keycloak/services/target/pit-reports/`, copiado a `results/pit-{antes,despues}/` |
| Cobertura UI (v8) | `docker compose run --rm ui-tests test src/organizations/DetailOrganization.test.tsx --coverage.enabled=true --coverage.provider=v8 --coverage.include=src/organizations/DetailOrganization.tsx --coverage.reporter=text --coverage.reporter=html --coverage.reporter=json --coverage.reporter=json-summary --coverage.reportsDirectory=/results/cobertura-ui-despues` | `results/cobertura-ui-{antes,despues}/` |
| Mutación del esquema | `bash delivery1/scripts/mutacion-esquema.sh` (desde la raíz del repo) | `results/mutacion-esquema-{antes,despues}.txt` |
| Resúmenes | `python -I delivery1/scripts/jacoco-alcance.py <jacoco.xml>` y `python -I delivery1/scripts/pit-resumen.py <mutations.xml>` | `results/jacoco-*/resumen-alcance.md` y `results/pit-*/resumen.md` |

**Configuración.**
El perfil Maven `sq-adecuacion` está en `keycloak/services/pom.xml`: JaCoCo 0.8.16, PIT 1.30.2, `pitest-junit5-plugin` 1.2.3, `junit-platform-launcher` 6.1.3 y mutadores `DEFAULTS`.
Solo se activa con `-Psq-adecuacion` y no toca código de producción.
El `argLine` del Surefire padre no incluye `@{argLine}`, así que el perfil antepone el agente de JaCoCo (`@{sqJacocoArgLine}`).
En UI se agregó `@vitest/coverage-v8` 4.1.11 como devDependency de `admin-ui`; es la misma versión que vitest y actualiza `pnpm-lock.yaml`.

**Alcance.**
El contrato (REQ-03/REQ-04) cubre:
- `OrganizationMemberValidator` completo;
- de `OrganizationResource`: el constructor, `get()`, `delete()` y `update()`;
- de `OrganizationsResource`: el constructor, `create()` y `get(orgId)`.

Quedan **fuera de alcance**, declarados como tales y no como cobertura faltante:
- `search`, `getOrganizationCount`, `getOrganizations` y `resolveIdentityProvider`;
- los localizadores de subrecursos (`members`, `invitations`, `identityProvider`, `groups`).

Las tablas muestran la cifra de la clase completa (la del reporte HTML) **y** la cifra restringida al alcance.

---

## 1. Cobertura de ramas

### 1.1 Lógica y API (JaCoCo)

Fuentes: `results/jacoco-antes/resumen-alcance.md`, `results/jacoco-despues/resumen-alcance.md` (derivados de `jacoco.xml`), y `jacoco.csv` y `index.html` en las mismas carpetas.

| Clase | Ramas, clase completa (antes → después) | Ramas, alcance (antes → después) | Líneas, alcance (antes → después) |
|---|---|---|---|
| `OrganizationMemberValidator` | 36/36 (100 %) → 36/36 (100 %) | 36/36 → **36/36 (100 %)** | 66/67 (98,5 %) → **67/67 (100 %)** |
| `OrganizationResource` | 7/8 (87,5 %) → 8/8 (100 %) | 7/8 → **8/8 (100 %)** | 24/24 → **24/24 (100 %)** |
| `OrganizationsResource` | 9/30 (30,0 %) → 10/30 (33,3 %) | 9/10 → **10/10 (100 %)** | 31/31 → **31/31 (100 %)** |

**Qué no se ejecutaba antes y por qué** (números de línea reales de los archivos fuente):

| Clase:línea | Elemento | Causa | Acción |
|---|---|---|---|
| `OrganizationMemberValidator.java:55` | `getId()` | Faltaba un caso: ningún test consultaba el id del validador | Se agregó **EP-3.5** |
| `OrganizationResource.java:68` | Rama `session == null` del constructor | Faltaba un caso: el guard defensivo nunca se ejercitaba | Se agregó **EX-4.4** |
| `OrganizationsResource.java:83` | Rama `session == null` del constructor | Ídem | Se agregó **EX-5.5** |

**Qué sigue sin ejecutar después, y por qué:**
- `OrganizationResource.java:140, 145, 150, 155`: `members()`, `invitations()`, `identityProvider()` y `groups()`.
  Son localizadores JAX-RS de subrecursos fuera del alcance.
  Cada uno solo construye otro recurso; probarlos es probar esos otros componentes.
- `OrganizationsResource.java:158–193, 242–258, 277–280`: `search`, `resolveIdentityProvider`, `getOrganizationCount` y `getOrganizations`, con 20 ramas.
  Son endpoints de listado y conteo que no se seleccionaron como componente (REQ-04). Por eso la clase completa queda en 33,3 %.

### 1.2 UI (`DetailOrganization.tsx`, cobertura v8 de vitest)

Fuentes: `results/cobertura-ui-antes.log`, `results/cobertura-ui-despues.log` y `results/cobertura-ui-*/coverage-final.json` (HTML en `index.html`).

| Medida | Antes (10 tests) | Después (12 tests) |
|---|---|---|
| Ramas | **100 %** (2 puntos de decisión: `if (!org)` en la l. 72 y `adminEventsEnabled && hasAccess(...)` en la l. 197; todos sus caminos ejecutados) | **100 %** |
| Sentencias | 90,9 % | **93,9 %** |
| Funciones | 66,7 % | **77,8 %** |
| Líneas no cubiertas | 108, 165–206 | 165–206 (funciones de las l. 165 y 206) |

**Análisis:**
- **l. 108**, `save={() => save(form.getValues())}` de la cabecera: faltaba un caso. Se agregaron **ST-6.3** (deshabilitar y confirmar → guarda con `enabled=false`) y **ST-6.4** (cancelar → no guarda).
- **l. 165**, el `reset` de la pestaña *Attributes*: solo lo invoca `AttributesForm`, un hijo fuera de la unidad. Probarlo es probar `AttributesForm`. No se agrega.
- **l. 206**, el `onSelect` de las sub-pestañas de *Events*: es un cambio de pestaña interno, cuyo contenido es un stub (`AdminEvents`). No tiene contrato observable de este componente.

### 1.3 Datos (`ORG`, `ORG_DOMAIN`): cobertura de restricciones

**Por qué esta medida.**
No existe una herramienta estándar de cobertura de ramas para DDL.
El "código" del componente de datos son sus restricciones, y cada una tiene dos lados observables: el dato que **acepta** y el que **rechaza**.
La analogía con la cobertura de ramas es directa: una restricción cubierta solo por su lado aceptado es como un `if` del que solo se ejecutó la rama `true`.
Se mide entonces la fracción de lados ejercitados, y se valida con mutación (§2.3): quitar la restricción debe poner algún caso en rojo.

Fuente: los casos y sus veredictos en `results/latest/resumen.txt` (también en `results/sql-tests.txt`).

| Restricción | Lado aceptado | Lado rechazado |
|---|---|---|
| ORG PK (`ID`) | EP-1.1 | EX-1.7 |
| ORG `ENABLED`/`REALM_ID`/`GROUP_ID`/`NAME`/`ALIAS` NOT NULL | EP-1.1 | EX-1.5 / EX-1.3 / EX-1.4 / EX-1.1 / EX-1.2 |
| ORG `NAME` ≤ 255 | BV-1.1 | BV-1.2 |
| ORG `REDIRECT_URL` ≤ 2048 | BV-1.3 | BV-1.4 |
| ORG `DESCRIPTION` ≤ 4000 | BV-1.5 | BV-1.6 |
| `DESCRIPTION`/`REDIRECT_URL` nullable | EP-1.2 | (no tiene lado rechazado) |
| `UK_ORG_NAME (REALM_ID, NAME)` | DT-1.2, DT-1.3, DT-1.4 | DT-1.1 |
| `UK_ORG_ALIAS (REALM_ID, ALIAS)` | DT-1.6 | DT-1.5 |
| `UK_ORG_GROUP (GROUP_ID)` | DT-1.2 | EX-1.6 |
| ORG_DOMAIN PK `(ID, NAME)` | EP-2.1 (y EX-2.12 *(nuevo)*: mismo ID con otro NAME, característico de la PK compuesta) | EX-2.11 *(nuevo)* |
| ORG_DOMAIN `ID` NOT NULL | EP-2.1 | EX-2.13 *(nuevo)* |
| ORG_DOMAIN `NAME`/`VERIFIED`/`ORG_ID`/`REALM_ID`/`AUTO_REDIRECT` NOT NULL | EP-2.1 | EX-2.1 / EX-2.2 / EX-2.3 / EX-2.4 / EX-2.5 |
| `AUTO_REDIRECT` DEFAULT false | EP-2.2 | (no aplica) |
| ORG_DOMAIN `NAME` ≤ 255 | BV-2.1 | BV-2.2 |
| `UK_ORG_DOMAIN_REALM_NAME` | DT-2.3 | DT-2.1, DT-2.2 |
| `FK_ORG_DOMAIN_ORG` (+ ON DELETE CASCADE) | EP-2.1; cascada EX-2.8 | EX-2.6 |
| `FK_ORG_DOMAIN_IDP` (+ ON DELETE SET NULL) | EP-2.1, EP-2.2 (NULL); SET NULL EX-2.9 | EX-2.7 |

**Regla de conteo.**
- PK, NOT NULL, longitud, UNIQUE y FK tienen 2 lados (aceptado y rechazado).
- Columna nullable, DEFAULT y regla ON DELETE tienen 1 lado (su comportamiento).

**Cuenta:**
- `ORG` = PK 2 + NOT NULL 5×2 + longitudes 3×2 + nullable 2 + UNIQUE 3×2 = **26**.
- `ORG_DOMAIN` = PK 2 + `ID` NOT NULL 2 + NOT NULL 5×2 + DEFAULT 1 + longitud 2 + UNIQUE 2 + FK_ORG 2 + CASCADE 1 + FK_IDP 2 + SET NULL 1 + `IDP_ID` nullable 1 = **26**.
- Total: **52**.

**Resultado:**
- **Antes:** 50/52 lados (96,2 %). Faltaban el lado rechazado de la PK `(ID, NAME)` de ORG_DOMAIN y el de `ID` NOT NULL.
- **Después:** **52/52 (100 %)**, con EX-2.11 y EX-2.13. EX-2.12 caracteriza además que la PK es compuesta, y es el caso que mata al mutante M-D29.

---

## 2. Mutación

### 2.1 Lógica y API (PIT 1.30.2, mutadores DEFAULTS)

Fuentes: `results/pit-antes/` y `results/pit-despues/` (`index.html` y `mutations.xml`), sus `resumen.md` y `results/pit-{antes,despues}.log`.

| Clase | Alcance | Antes: muertos / generados | Después: muertos / generados |
|---|---|---|---|
| `OrganizationMemberValidator` | toda | 33/35 (94 %): 1 sobrevive, 1 sin cobertura | **34/35 (97 %)**: 1 sobrevive (equivalente) |
| `OrganizationResource` | `<init>`, `get`, `delete`, `update` | 11/12 (91 %) | **12/12 (100 %)** |
| `OrganizationsResource` | `<init>`, `create`, `get` | 13/15 (86 %) | **15/15 (100 %)** |
| **Total en el alcance** | | **57/62 = 91,9 %** | **61/62 = 98,4 %** (61/61 = 100 % excluyendo el equivalente) |
| Total general, informado por PIT | | 57/94 (61 %); test strength 93 % | 61/94 (65 %); test strength 98 % |

Los 32 mutantes "sin cobertura" del total general están todos en métodos fuera del alcance (§1.1).
Por eso el 61–65 % general no mide la calidad de las pruebas del componente seleccionado.
*Test strength* es lo que mide PIT sobre los mutantes cubiertos.

### 2.2 Análisis de sobrevivientes

Procedimiento de E2.3 del laboratorio.
Detalle de quién mata a cada uno: `results/pit-despues/sobrevivientes-antes-y-quien-los-mata.md`.

| Clase.método:línea | Mutador PIT | Antes | Por qué sobrevivía | Cambio en los tests | Después |
|---|---|---|---|---|---|
| `OrganizationMemberValidator.getId:55` | EmptyObjectReturnVals (`return ""`) | NO_COVERAGE | Caso faltante | **EP-3.5** (nuevo): `getId()` = `"organization-member-validator"` = `ID` | KILLED por EP-3.5 |
| `OrganizationResource.<init>:68` | RemoveConditional_EQUAL_ELSE (`session == null` → false) | SURVIVED | Caso faltante: nunca se construía sin sesión | **EX-4.4** (nuevo): construido sin sesión, `get()` devuelve la representación (con el mutante: NPE) | KILLED por EX-4.4 |
| `OrganizationsResource.<init>:83` | RemoveConditional_EQUAL_ELSE | SURVIVED | Ídem | **EX-5.5** (nuevo): sin sesión, `get(orgId)` → 404 "Organizations not enabled for this realm." (con el mutante: NPE) | KILLED por EX-5.5 |
| `OrganizationsResource.create:105` | VoidMethodCall (se quita `Organizations.checkEnabled`) | SURVIVED | Caso faltante: `create` nunca se probó con la feature deshabilitada (sí `get`, EX-5.1) | **EX-5.6** (nuevo): feature deshabilitada → 404 y no se crea nada | KILLED por EX-5.6 |
| `OrganizationMemberValidator.resolveExpectedDomainsForManagedUser:136` | RemoveConditional_EQUAL_ELSE (`brokers.isEmpty()` → false) | SURVIVED | **Mutante equivalente** (justificación abajo) | — | SURVIVED (equivalente) |

**Justificación del equivalente (línea 136).**
Con el mutante, una lista vacía de brokers ya no sale por `return Set.of()`.
Pasa a `brokerAliases = ∅`, luego `getDomains().filter(d -> ∅.contains(...))`, que devuelve un conjunto vacío.
Ese es el mismo valor que devuelve el `return` temprano, así que la salida observable del validador no cambia para ninguna entrada.
La única diferencia es que con el mutante se invoca `organization.getDomains()`.
Matarlo exigiría verificar que `getDomains()` *no* se llama, lo que acopla el test a la implementación y no al contrato.
Se declara equivalente y no se fuerza.

### 2.3 Datos: mutación del esquema

Cada mutante altera **una** restricción del esquema migrado: la quita o le cambia el alcance (por ejemplo, la unicidad por realm pasa a ser global).
Luego se ejecuta la suite SQL completa y se restaura la restricción.
Un mutante muere si la suite sale con exit ≠ 0 y algún caso queda en FAIL.

Fuentes: `results/mutacion-esquema-antes.txt` (27 mutantes) y `results/mutacion-esquema-despues.txt` (30 mutantes). Ambos terminan con `schema-check` 25/25.

| | Antes | Después |
|---|---|---|
| Mutantes | 27 (M-D01…M-D27) | 30 (+ M-D28 sin PK de ORG_DOMAIN, M-D29 PK solo `(ID)`, M-D30 `ID` sin NOT NULL) |
| Muertos | 27 (100 %) | **30 (100 %)** |
| Casos que matan los nuevos | — | M-D28 → EX-2.11; M-D29 → EX-2.12; M-D30 → EX-2.11, EX-2.13 |

Antes, los mutantes M-D28…M-D30 no existían en la batería; con la suite de antes habrían sobrevivido, porque ningún caso ejercitaba la PK de `ORG_DOMAIN`.
Por eso el 100 % "antes" estaba sobreestimado.
Se agregaron los mutantes y sus casos de forma conjunta.

**Mutantes no aplicados (justificación):**
- **PK de `ORG`:** la referencian `fk_org_domain_org`, `fk_org_invitation_org`, `fk_group_organization` y `fk_org_idp_org`. Quitarla exige `CASCADE` sobre esas FKs, y restaurarla reescribe tablas ajenas al componente.
  EX-1.7 ejercita su lado rechazado.
- **`NOT NULL` de `ORG_DOMAIN.NAME`:** forma parte de la PK `(ID, NAME)`, así que es imposible mientras la PK exista.
  Sí queda cubierto por M-D28/M-D30 en combinación.

---

## 3. Resumen

| Componente | Cobertura (medida) | Mutación (medida) |
|---|---|---|
| `ORG` / `ORG_DOMAIN` | Restricciones: 50/52 → **52/52 lados** | Esquema: **30/30** mutantes muertos |
| `OrganizationMemberValidator` | Ramas **36/36**; líneas 66/67 → **67/67** | PIT 33/35 → **34/35** (1 equivalente) |
| `OrganizationResource` (alcance) | Ramas 7/8 → **8/8** | PIT 11/12 → **12/12** |
| `OrganizationsResource` (alcance) | Ramas 9/10 → **10/10** | PIT 13/15 → **15/15** |
| `DetailOrganization` | Ramas **100 %**; sentencias 90,9 % → **93,9 %** | No se aplicó Stryker (opcional en REQ-07). Se hicieron 4 mutaciones manuales, E-U1…E-U4, todas muertas (`results/ui-fallas-inyectadas.txt`) |

Casos agregados por esta adecuación:
- **Java:** EP-3.5, EX-4.4, EX-5.5 y EX-5.6.
- **UI:** ST-6.3 y ST-6.4.
- **SQL:** EX-2.11, EX-2.12 y EX-2.13.

Total actual: **114 casos**, todos en PASS (`results/latest/resumen.txt`).
