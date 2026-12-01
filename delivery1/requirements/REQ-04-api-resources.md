# REQ-04 — API: `OrganizationsResource` y `OrganizationResource`

## Objetivo
Verificar los manejadores REST de organizaciones en aislamiento: autorización, códigos de error y efectos (eventos de administración, llamadas al proveedor).

## Corrección de diseño respecto a la entrega anterior
`OrganizationResource.get()` **no** verifica permisos ni devuelve 404. Eso lo hace `OrganizationsResource.get(orgId)` antes de construirlo (el código lo documenta como precondición). Los casos DT-4.2 y DT-4.3 de la entrega anterior estaban asignados al componente equivocado. Esto se reporta como hallazgo de especificación en REQ-09 §9.

## Ubicación
- Clases: `keycloak/services/src/main/java/org/keycloak/organization/admin/resource/`
- Tests: `keycloak/services/src/test/java/org/keycloak/organization/admin/resource/` (mismo paquete), con copia en `delivery1/tests/java/...`.
- Se elimina `delivery1/tests/java/org/keycloak/sq/logic/OrganizationResourceTest.java`.

## Contratos (fuente: código + anotaciones OpenAPI `@APIResponse`, que cuentan como documentación)
**`OrganizationsResource.get(orgId)`**
- La feature debe estar habilitada (`Organizations.checkEnabled`).
- `orgId` en blanco → 400 "Id cannot be null.".
- No existe y el llamador puede consultar → 404 "Organization not found.". No existe y no puede → 403.
- Existe sin permiso de ver → 403 (`requireView`).
- Existe con permiso → devuelve un `OrganizationResource` y fija la org en el contexto de la sesión.

**`OrganizationsResource.create(rep)`**
- Sin permiso de administrar → 403.
- `rep` nulo → 400.
- URL de redirección inválida → 400.
- Nombre o alias duplicado (`ModelDuplicateException`) → 409.
- Éxito → 201 con `Location` terminado en el id nuevo y evento admin `CREATE`.

**`OrganizationResource`**
- `delete()`: requiere permiso de administrar. Si el proveedor la elimina → 204 y evento `DELETE`; si no → 400.
- `update(rep)`: requiere permiso de administrar. Si cambia el nombre a uno existente → 409. Si el nombre no cambia, no se consulta duplicado. URL inválida → 400. Éxito → 204 y evento `UPDATE`.
- `get()`: devuelve la representación. **[Precondición]** el llamador ya pasó por `OrganizationsResource.get`.

Leer `OrganizationsValidation.validateUrl` y decidir si es parte de la unidad (función pura del mismo módulo) o un doble. Justificarlo en la sección de aislamiento. Si es parte de la unidad, sus límites entran como BVA: null, vacío, `http`, `https`, malformada.

## Dependencias y dobles
| Dependencia | Doble |
|---|---|
| `KeycloakSession` (+ `getProvider`, `getContext`, `identityProviders`) | mock |
| `OrganizationProvider` | mock/fake |
| `AdminPermissionEvaluator` y `auth.orgs()` | mock con deep stubs o un mock explícito para `orgs()`. Los métodos `require*` son `void` y señalan la falta de permiso lanzando `ForbiddenException` |
| `AdminEventBuilder` | mock (verificación de interacción: operación y `success()`) |
| `Organizations.checkEnabled`, `ModelToRepresentation`, `RepresentationToModel`, `AdminPermissionsSchema` (estáticos) | `mockStatic` donde haga falta, cerrados en cada test |

## Casos
Tabla de decisión por endpoint (permiso × existencia × validez × duplicado), EP/BVA para `orgId` en blanco y la URL, y un caso excepcional por cada código de error. IDs: `DT-4.x` para `OrganizationResource` y `DT-5.x` para `OrganizationsResource`, más `EX-4.x`/`EX-5.x` y `BV-x`.

## Oráculo
- Errores: verificar la **excepción**, el **status HTTP** y el **mensaje** que transporta.
- Éxitos: status, `Location` y verificación de interacción (`provider.remove` llamado una vez; evento con la operación correcta; en los caminos de error **no** se emite evento).
- Prohibido `assertNotNull(resource)` o `assertDoesNotThrow` como único oráculo.

## Criterios de aceptación
- [x] Todos los casos pasan con `java-tests` y los reportes están en `results/`. Resultado: **32/32** (OrganizationsResourceTest 21, OrganizationResourceTest 11) en `results/java-tests-REQ-04-sin-red.log`, `results/surefire/` y `results/java-veredictos.txt`.
- [x] Al quitar `auth.orgs().requireManage(...)` de `delete()`, falla el caso 403. Al intercambiar 404 y 403 en `get(orgId)`, fallan sus casos. Se documenta en REQ-08 y se revierte. E-A1 → FAIL en DT-4.2 (y en DT-4.3, que verifica `requireManage(org)`). E-A2 → FAIL en DT-5.1 y DT-5.2. Ambos revertidos, con verificación de que coinciden con HEAD (`results/java-fallas-inyectadas.txt`).
- [x] Ningún test usa red ni base de datos. Se ejecutaron en un contenedor **sin interfaz de red** (`network_mode: none`, solo `lo`; `kc-db` no resuelve) y con Maven offline → 32/32 (`results/java-tests-REQ-04-sin-red.log`).

## Bitácora
- 2026-11-30 · **Contrato rehecho desde el código y las `@APIResponse`** (`evidence/diseno-REQ-02-03-04.md` §3).
  Se confirmó el hallazgo de especificación: `OrganizationResource.get()` declara en su Javadoc la precondición de haber pasado por `OrganizationsResource.get(orgId)`. DT-4.1 verifica que `get()` no consulta permisos.
- 2026-11-30 · **Decisión de aislamiento.** `OrganizationsValidation.validateUrl` y `Organizations.checkEnabled` se tratan como **parte de la unidad**: son funciones puras cuyas entradas (`provider.isEnabled()`, `auth.orgs().canQuery()`, la URL) ya controlan los dobles.
  La URL se probó con BVA: null, `""`, http y https aceptadas; ftp, relativa y con espacio rechazadas.
  `ModelToRepresentation` y `RepresentationToModel` van con `mockStatic`. `AdminEventBuilder` es un mock con `RETURNS_SELF`.
- 2026-11-30 · Se eliminó `delivery1/tests/java/org/keycloak/sq/logic/OrganizationResourceTest.java` (`git rm`).
  Tests nuevos: `OrganizationResourceTestSupport` (dobles y oráculos comunes), `OrganizationsResourceTest` y `OrganizationResourceTest`. Copia en `delivery1/tests/java/org/keycloak/organization/admin/resource/`.
- 2026-11-30 · Primera compilación con 2 errores del test: el campo `org` tapaba el paquete `org.mockito`, y `toModel(any(), any())` era ambiguo. Se corrigieron → 32/32.
- 2026-11-30 · `keycloak/services/pom.xml`: Surefire usa `JUnit5Xml30StatelessReporter` con `usePhrasedTestCaseMethodName`, para que los reportes muestren el `@DisplayName` con el ID. Es **configuración de plugin de test, no de producción**.
  Se probó también `JUnit5StatelessTestsetInfoTreeReporter`; no existe en Surefire 3.5.6 sin una extensión externa y se descartó.
- 2026-11-30 · `bash delivery1/scripts/inyectar-falla.sh` E-A1 (quitar `requireManage` de `delete`) y E-A2 (intercambiar 404/403) → rojo, exit 1, revertido (`results/java-fallas-inyectadas.txt`).
- 2026-11-30 · Sin red: `docker compose -f docker-compose.yml -f docker-compose.sin-red.yml run --rm java-tests test 'OrganizationsResourceTest,OrganizationResourceTest' -o` → 32/32. El contenedor solo tiene `lo` y `kc-db` no resuelve.
- 2026-11-30 · **Hallazgos:**
  - H-A1: `update(null)` produce NPE (500) en vez de 400. EX-4.3 lo caracteriza.
  - H-A2: `create` responde 409, pero su OpenAPI no lo declara (DT-5.6).
  - H-A0: la entrega anterior asignó el 404/403 al componente equivocado.
- **Pendiente (REQ-08):** demostrar el rojo de los casos de API no tocados por E-A1/E-A2.
