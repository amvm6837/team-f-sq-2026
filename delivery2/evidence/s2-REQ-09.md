# REQ-09 — S2: contrato `keycloak-admin-client` ↔ Admin REST (K2), en ambos lados

Equipo F · 2026-12-01 · Alimenta las **secciones 4, 6 y 8** del documento `team-F-p2` (REQ-13).
Casos: C1–C8, A1–A3 y C-T de `diseno-casos-REQ-04.md`. Contrato: `contratos-REQ-03.md` §3 (K2-##).

## 1. Artefactos

| Artefacto | Qué es |
|---|---|
| [`../contracts/organizations-api.json`](../contracts/organizations-api.json) | **El** contrato, *consumer-driven*: 16 interacciones (C1, C1b, C2, C3, C4, C4b, C5, C5b, C6, C6b, C7, C7b, C8, A1, A2, A3). Cada una tiene estado del proveedor, llamada real del cliente, petición (método, ruta con plantillas, query, JSON/texto/`multipart`), respuesta y reglas (regex por ruta JSON, `len=N`, cabeceras). C6b es solo del proveedor. |
| `../it/src/test/java/team/f/it/s2/S2ContractProviderTest.java` + `ContractMatcher.java` | **Lado proveedor** (JUnit, sin Node): construye el estado, reproduce la petición **tal como la emite el cliente** contra el Keycloak efímero y compara por tipo + reglas. El fallo nombra la interacción y la ruta JSON. |
| `../contracts/consumer/organizations.contract.test.ts` + `vitest.config.mjs` | **Lado consumidor** (vitest, sin Keycloak): `fetch` falso que responde lo del contrato, **métodos reales** de `KeycloakAdminClient.organizations` (código fuente de `../../keycloak/js/libs/keycloak-admin-client/src`), verificación de la petición emitida y de la interpretación del resultado. Incluye C-T. |
| `../scripts/suite.sh s2` / `../scripts/s2-consumidor.sh` | Un comando por lado. Los dos leen el **mismo** archivo (propiedad `contract` / variable `CONTRACT`). |
| `../scripts/s2-mutar-contrato.py` | Copias mutadas del contrato para E2.1 y E2.2 (en `../results/s2-experimentos/`) |

**Desvío respecto de REQ-09**: el test del consumidor **no** está en `keycloak/js/apps/admin-ui/src/__integration__/`, sino en `delivery2/contracts/consumer/`.
Con el nombre `*.test.ts` dentro de `admin-ui`, la corrida completa de vitest de D1 lo habría recogido (y fallado sin `CONTRACT`), y la regla 1 de `../CLAUDE.md` prohíbe afectar a D1.
Se ejecuta con el vitest instalado en `admin-ui` (volúmenes propios de D2) y una configuración propia. No se añadió **ningún** archivo dentro de `keycloak/`.

## 2. Resultado con el código intacto (los dos lados por separado)

| Lado | Corridas | Resultado |
|---|---|---|
| Proveedor | `../results/s2/20261201-173912/`, `../results/s2/20261201-174406/` | **16/16 PASS** en las dos |
| Consumidor | `../results/s2-consumidor/20261201-173851/`, `../results/s2-consumidor/20261201-174514/` | **15/15 interacciones PASS** + **C-T FAIL (H-8)** + corrección de C-T PASS, en las dos |

Lo que la ejecución mostró (y corrigió) del contrato escrito en papel:

| Descubrimiento | Cómo apareció | Efecto |
|---|---|---|
| **PC-2 resuelto**: el proveedor declara `@Consumes(x-www-form-urlencoded)` en `invite-user`, pero **acepta** el `multipart/form-data` que envía el cliente | C5 y C5b del proveedor, reproducidos en `multipart`: 204 | La discrepancia es solo de la interfaz publicada; queda como problema de documentación, no como defecto |
| **PC-1 confirmado**: `POST` con nombre duplicado → 409 `{errorMessage}`, no declarado en `@APIResponses` | A2 (los dos lados) | Problema de contrato para §8 |
| **PC-3 confirmado**: `/admin/realms/{realm}/orgs/{id}/invitations` (la ruta de la documentación) → 404 | C6b | Problema de documentación para §8 |
| El cliente emite **`/organizations/`** (con barra final) en `find` y `create` | El primer intento del consumidor (`20261201-173806`) falló en C1, C1b, C3, A1 y A2 | El contrato se corrigió para reflejar la petición real, y el proveedor **acepta** la barra (16/16) |
| Ante un 404, el cliente devuelve **`null`** (`agent.ts:299`), no `undefined` | Primer intento del consumidor, C4b | Corregidos la cláusula K2-03 (REQ-03) y el caso C4 (REQ-04) |
| El contrato pedía `description` en C4, que Keycloak omite si es nula | Primer intento del proveedor (`20261201-173514`) | El ejemplo se quitó del contrato: el consumidor no la necesita (`description?` en `organizationRepresentation.ts`) |
| Los 500 inesperados usan `{error, error_description}` (O-2, S1) | — | El consumidor lee `error` o `errorMessage` (`fetchWithError.ts:1`): compatible |

## 3. Hallazgo

| ID | Partes y conector | Esperado | Observado | Causa y corrección propuesta |
|---|---|---|---|---|
| **H-8** | Admin UI / `keycloak-admin-client` → Keycloak (K2) | Si el proveedor no responde, el consumidor reporta un error en ≤ 10 s (K2-16, [Equipo]) | El cliente creado **como en la Admin UI** sigue **sin respuesta a los 10 s**: la promesa nunca se resuelve, y la pantalla quedaría en "cargando" | `admin-client.tsx:27-29` crea el cliente sin `timeout`, y `agent.ts:250-254` solo aborta si hay `timeout`. **Corrección demostrada y no aplicada**: el mismo cliente con `timeout: 5000` rechaza con `TimeoutError` a los 5 s (test "C-T corrección", PASS). Es el E4.1/B5 del laboratorio en el sistema real. |

## 4. Experimentos (matrices: [`../results/s2/matriz-experimentos.txt`](../results/s2/matriz-experimentos.txt), [`../results/s2-consumidor/matriz-experimentos.txt`](../results/s2-consumidor/matriz-experimentos.txt))

| Exp. | Qué se rompe | Proveedor | Consumidor | Carpetas |
|---|---|---|---|---|
| **E2.1** | En el contrato, `alias` → `slug` en las respuestas esperadas | **C1b y C4 en rojo**, con la interacción y la ruta: `$[0].slug: falta (se esperaba string)`, `$.slug: falta (regla ^acme$)` | Sigue en verde: `keycloak-admin-client` **no interpreta** los campos, solo devuelve el JSON, así que el *stub* y el resultado coinciden. Quien lee `alias` es la Admin UI (componentes de organizaciones): un renombre solo del lado del contrato se detecta en el proveedor, no en el cliente. | `s2/20261201-175510-E2.1`, `s2-consumidor/20261201-175618-E2.1`, `s2-experimentos/contrato-E2.1.json` |
| **E2.2** | Contrato demasiado fuerte: en C4 se exige `$.domains[0].verified = true` (lo observado es `false`) | **Solo C4 en rojo**: `$.domains[0].verified: "false" no cumple ^true$` | En verde (las reglas son del proveedor) | `s2/20261201-175636-E2.2`, `s2-consumidor/20261201-175742-E2.2`, `s2-experimentos/contrato-E2.2.json` |
| **E2.3** | En el cliente, `keyTransform clientId → "client_id"` pasa a `"clientId"` (cambio temporal en `organizations.ts`) | — (el proveedor no ve el cliente) | **Solo C5 en rojo**: `query client_id: expected null to be 'account'`. C5b no pasa `clientId` y no se afecta. Revertido en el mismo paso: `E2.3 revertido: git diff vacío en organizations.ts`. | `s2-consumidor/20261201-175759-E2.3` (incluye `E2.3.diff`) |

**Tests que no se vieron fallar por un experimento propio**: en el proveedor, C1, C2, C3, C4b, C5, C5b, C6, C6b, C7, C7b, C8 y A1–A3. En el consumidor, todos salvo C5 y C-T.
Todos usan el mismo mecanismo que sí se vio fallar: comparación de estado, tipo, reglas y cabeceras en el proveedor (E2.1, E2.2); comparación de la petición emitida en el consumidor (E2.3, y las 6 discrepancias reales del primer intento, §2).
Se declara como **limitación**: no hay un experimento por interacción.

## 5. Por qué K2 se verifica por contrato y K3/K4 con sustitutos (pregunta del laboratorio)

- **K2** une dos componentes **del mismo sistema** que evolucionan en repositorios y lenguajes distintos (TypeScript y Java), y que se despliegan por separado. Un contrato compartido permite verificar cada lado **sin el otro**: el consumidor corre sin Keycloak (segundos) y el proveedor sin Node. Así se detecta *quién* rompió la interfaz (E2.1 lo atribuye al proveedor; E2.3, al consumidor). Un test de extremo a extremo solo diría "algo falló".
- **K3 y K4** unen Keycloak con **partes externas** (SMTP e IdP corporativos) que el equipo no controla ni puede versionar. No hay "otro lado" donde correr un test de contrato. Lo que se puede hacer es sustituir la parte por algo que reproduzca su interfaz publicada, incluidas sus fallas (Mailpit con *chaos*, un 2.º Keycloak, Toxiproxy), y observar al otro lado del conector (buzón, BD, navegador).
- **Límite del contrato** (lab: "matching by type misses format defects"): el contrato verifica forma y reglas, pero no que el proveedor **persista** lo que acepta. Eso lo cubre S1 (por ejemplo, H-1: el contrato acepta `name` como string, pero 256 caracteres dan 500).

## 6. Cierre de S2 (estilo laboratorio §8)

| | S2 |
|---|---|
| Conector | K2 (HTTP/JSON y `multipart`), por contrato |
| La otra parte | Consumidor: *stub* generado del contrato. Proveedor: Keycloak real. |
| Oráculo | El archivo de contrato (tipo + reglas + cabeceras) |
| Qué mostró romperlo | Un cambio del proveedor se detecta sin el consumidor (E2.1, E2.2), y uno del consumidor sin el proveedor (E2.3). El contrato escrito "en papel" tenía 3 errores que solo la ejecución mostró (barra final, `null`, campo opcional). La interfaz publicada difiere de lo que el proveedor acepta (PC-1, PC-2). Falta un tiempo límite en el consumidor (H-8). |
| Qué no puede mostrar | Si el contrato es lo que la **UI** necesita (los componentes no se renderizan aquí); comportamiento con datos reales grandes (paginación); autorización por rol (se usó el admin de `master`); que el proveedor persista lo que acepta (lo cubre S1) |
