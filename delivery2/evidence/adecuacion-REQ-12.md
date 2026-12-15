# REQ-12 — Adecuación: cobertura de interacción y detección de defectos (PDF §3.5)

Equipo F · 2026-12-01 · Alimenta la **sección 7** del documento `team-F-p2` (REQ-13).
El PDF no fija un umbral mínimo: lo que se evalúa es el análisis.

**Corrida de referencia**: `../results/20261201-193625/`, todas las suites con `pwsh ./run-tests.ps1`: 71 veredictos, 59 PASS, 12 FAIL (todos hallazgos `[H-#]`), 0 ERROR (`../results/runner-final-REQ12.txt`).
**Cobertura**: [`../results/cobertura-final.md`](../results/cobertura-final.md), generada por [`../scripts/cobertura.py`](../scripts/cobertura.py) a partir de la evidencia de esa corrida, no a mano.

## 1. Cómo se mide (no es cobertura de código)

| Conector | Denominador | Numerador (evidencia de la corrida) |
|---|---|---|
| K2 | Las 22 operaciones de `keycloak-admin-client` para organizaciones (`organizations.ts`, parseado por el script) | Peticiones en el *access log* HTTP de Keycloak (`keycloak-*.log` de cada suite), por método + plantilla de ruta + código |
| K1 | Las tablas de la interfaz de K1 (+ `realm` y `redirect_uris`, que aparecieron en H-5) | `pg_stat_user_tables` (insert/update/delete) al cerrar cada entorno (`k1-estadisticas-*.tsv`; el arnés espera 11 s a que PostgreSQL publique las estadísticas) |
| K3 | Plantillas que puede emitir el flujo de organizaciones (invitación con registro, invitación con *action token*, verificación de email) | Buzón de Mailpit, registrado antes de cada vaciado y al cerrar (`k3-mensajes.tsv`) |
| K4 | Endpoints OIDC del IdP, por canal | *Access log* del contenedor `idp`. El canal se deduce de la IP de origen: Toxiproxy = *back-channel*; puerta de enlace de la red = navegador por el puerto mapeado. |
| Flujos | Flujos identificados en REQ-02 y `../CLAUDE.md` | Veredictos B# |

Cambios en el arnés para poder medirlo: `Env.recordCoverage()` (K1 + buzón al cerrar), `CoverageListener` (lo dispara al terminar el plan de JUnit, antes del *shutdown hook*) y `Mailpit.snapshot()` (K3).

## 2. Cobertura de interacción — resultado y análisis

### K2: 14 de 22 operaciones del cliente ejercitadas contra el proveedor real

Ejercitadas, con los códigos observados:
- `create`: 201, 400, 409, **500** (H-1, H-2) y un **200** (la petición colgada de D13, O-1).
- `find`, `count`, `findOne` (200/404), `updateById` (204/409), `delById`, `listMembers`, `addMember` (201/409), `invite` (204/400/409/500), `inviteExistingUser`, `linkIdp`, `updateIdentityProviderLink`, `listInvitations`, `deleteInvitation`.

**No ejercitadas (8)**, y por qué:

| Operación | Por qué no | Riesgo que queda |
|---|---|---|
| `resendInvitation` | Fuera de la selección. Comparte el envío síncrono de K3 con `invite`. | El reenvío tiene su propia rama (`OrganizationInvitationResource.java:428-449`): un fallo de SMTP podría dejar la invitación en otro estado. Es la ausencia más relevante. |
| `findInvitation` | Solo lectura; `listInvitations` cubre la forma | Bajo |
| `delMember`, `getMember`, `updateMembershipType` | Gestión de miembros ya creados; la feature bajo prueba en D1/D2 es el alta y la invitación | Cambiar `UNMANAGED`→`MANAGED` afecta al borrado en cascada (relevante para **H-9**) |
| `memberOrganizations`, `listIdentityProviders`, `unLinkIdp` | Lecturas o configuración inversa | Bajo |

Además, el *access log* registró una ruta que **no** usa el cliente: `GET …/orgs/{id}/invitations` → 404 (C6b, la ruta de la documentación, PC-3).
**Lado consumidor**: las 15 interacciones del contrato ejercitan el código real del cliente contra el *stub* (ver REQ-09), pero no aparecen en el *access log* porque no llegan al proveedor.

### K1: todas las tablas de la interfaz tienen escrituras

| Tabla | Quién la toca (insert/update/delete por suite) | Análisis |
|---|---|---|
| `org`, `keycloak_group` | Todas las suites (s1: 61 inserciones de `org`, por las altas y la carrera) | Alta y borrado (por el realm) cubiertos; actualizaciones solo en s1/s2 (C7, A3) |
| `org_domain` | s1 (D10), s2 (13), s4 (7), flujos (B2) | Cubierto |
| `org_invitation` | s3 (9), s2 (3), s4 (1, la de I7), flujos (4). **0 en s1** | Cubierto por S3/flujos; sin cobertura de vencimiento (`EXPIRES_AT`) |
| `user_group_membership` | 1–2 por suite | Pocas filas: la membresía se verifica en casos puntuales (D15, I2, I5, B1, B4) |
| `federated_identity` | **Solo s4** (2) | El broker solo crea identidad federada en el camino feliz (I2, I5); B2, I3, I4, I6 la impiden, y eso es lo esperado |
| `redirect_uris` | Todas (por la creación de realms); M8 intentó una URL de 2048 → H-5 | — |
| `s1-fallas` | Solo `user_entity`/`realm`/`redirect_uris` | Coherente: en D13/D14 **no** se insertó nada en `org` (sin datos a medias) |

### K3: plantillas cubiertas

- Invitación con **registro**: 15 correos (s3 8, flujos 4, s2 2, s4 1).
- Invitación a **usuario existente** (*action token*): 2 (M3b y C5b).
- **Verificación de email**: 1 (I5, a través de K4).

No cubierto: correos de **reenvío** (`resendInvitation`) y de restablecimiento de contraseña (fuera de la feature).
El *chaos* de Mailpit, el proxy deshabilitado, `reset_peer` y `timeout` cubren los cuatro tipos de falla de K3 (M6 ×3, M7, B4).

### K4: ambos canales, todos los endpoints que usa el broker

| Canal | Endpoints (s4 + flujos) |
|---|---|
| *Back-channel* (Keycloak → Toxiproxy → IdP) | `/.well-known/openid-configuration` (I1), `/certs` (6), `/token` (7) |
| *Front-channel* (navegador → puerto mapeado) | `/auth` (8), `/login-actions/authenticate` (7) |

No cubierto: `userinfo` (desactivado a propósito, ver el spike), *logout* por *back-channel* y refresco de tokens. El oráculo de canal añadido en I2 (§3, X5) convierte esta tabla en una aserción.

### Flujos

| Flujo identificado | Test |
|---|---|
| Invitar a usuario nuevo → correo → registro → miembro (principal) | B1 (FAIL, H-9) |
| Broker con dominio ajeno → rechazo (error) | B2 |
| Invitación revocada | B3 |
| Falla de SMTP / de PostgreSQL dentro del flujo | B4 (FAIL, H-9), B5 |
| **Usuario existente** confirma por *action token* | **No cubierto**: M3b abre la página de confirmación pero no la completa |
| **Invitación vencida** | **No cubierto**: exigiría manipular el tiempo del servidor o esperar el vencimiento |
| Broker con membresía **MANAGED** | **No cubierto**: todo S4 usa `UNMANAGED` |

### Matriz conector × aspecto (de `cobertura-final.md`; ✓ PASS, ✗ FAIL = hallazgo)

| Conector | conectividad | interfaz | datos / límite | error | tiempo | falla | contrato | flujo |
|---|---|---|---|---|---|---|---|---|
| K1 | D1✓ | D2✓ D6✓ D15✓ M3✓ I2✓ I3✗ I4✓ I5✓ I7✗ | D3✓ D4✗ D5✓ D7✗ D8✗ D9✗ D10✓ M2✓ M8✗ I3✗ I4✓ | D10✓ D11✓ B2✓ B3✓ | D12✗ | D13✗ D14✓ M6✓ B4✗ B5✓ | — | B1✗ B2✓ B3✓ B4✗ B5✓ |
| K2 | C1✓ | D2✓ D6✓ D15✓ C2✓ C3✓ C5✓ C6✓ C7✓ C8✓ | D3✓ D4✗ D5✓ D7✗ D8✗ D9✗ D10✓ C4✓ | D10✓ D11✓ A1✓ A2✓ A3✓ B3✓ | D12✗ C-T✗ | C-T✗ B4✗ | C1✓ … A3✓ (11 casos) | B1✗ B3✓ B4✗ |
| K3 | M1✓ | M3✓ M4✓ M5✓ I5✓ I7✗ | M2✓ M8✗ | M4✓ M5✓ B3✓ | M7✓ | M6✓ M7✓ B4✗ B5✓ | — | B1✗ B3✓ B4✗ B5✓ |
| K4 | I1✓ | I2✓ I3✗ I4✓ I5✓ I7✗ | I3✗ I4✓ | B2✓ | (I6✓, ver abajo) | I6✓ | — | B2✓ |
| K5 | — | — | — | — | — | — | — | — |

Huecos explicados:
- **"Contrato" en K1, K3 y K4**: es una decisión de diseño. El PDF pide un *contract test* en un conector (K2). K3 y K4 unen con partes externas que el equipo no controla, así que se verifican con sustitutos y oráculos al otro lado (REQ-09 §5). K1 tiene su contrato en el DDL y lo verifica S1.
- **"Tiempo" en K4**: la matriz lo deja vacío porque I6 está clasificado como "falla", pero I6 **sí** verifica K4-08 (página de error a los 5,14 s, por el `socket-timeout` de 5 s). Cubierto, con un solo caso.
- **K5 completo**: riesgo residual declarado en REQ-02 (Infinispan entre réplicas).

## 3. Detección de defectos inyectados en las interacciones

| ID | Defecto | Lado | Cómo se inyecta | Tests que lo detectan (salida) | Evidencia |
|---|---|---|---|---|---|
| **X1a** | **Renombrar un campo** de la petición: `keyTransform clientId → "client_id"` pasa a `"clientId"` | Consumidor (cliente JS) | Cambio temporal en `organizations.ts`, revertido (`git diff` vacío) — E2.3 | **C5 (consumidor)**: `query client_id: expected null to be 'account'` | `../results/s2-consumidor/20261201-175759-E2.3` |
| **X1b** | **Renombrar un campo** de la respuesta esperada: `alias → slug` | Contrato (lado consumidor) | Copia mutada del contrato — E2.1 | **C1b y C4 (proveedor)**: `$[0].slug: falta (se esperaba string)`, `$.slug: falta` | `../results/s2/20261201-175510-E2.1` |
| **X2** | **Cambiar un formato**: `domains` como lista de strings en lugar de objetos `{name, verified}` | Contrato (lado consumidor) | Copia mutada del contrato — E2.4 (nuevo) | **C1b y C4 (proveedor)**: `$[0].domains[0]: tipo object, se esperaba string`. **No** lo detectan C3 ni C7: el proveedor **acepta** strings en la entrada. Tampoco el lado consumidor (el cliente pasa el cuerpo sin interpretarlo). | `../results/s2/20261201-194821-E2.4`, `../results/s2-consumidor/20261201-193518-E2.4` |
| **X3** | **Estrechar un límite en un solo lado**: `org.name` → `varchar(200)` en la BD | BD | Variable del arnés — E1.2 | **D3**: `expected <201> but was <500>` (solo D3 de los que estaban en verde) | `../results/s1/20261201-164251-E1.2`, `../results/s1/matriz-experimentos.txt` |
| **X4** | *Timeout* SMTP del realm alto (parte lenta sin defensa) | Configuración de K3 | Fixture — E3.2 | **M7**: respuesta en > 7 s. Con el runner, el diff de los 71 veredictos contra la base es solo `PASS M7 → FAIL M7`. | `../results/runner-experimento-E3.2.txt`, `../results/s3/20261201-174818-E3.2` |
| **X5** | Broker con `tokenUrl`/`jwksUrl` por la **dirección equivocada** (la pública del navegador en lugar del canal interno) | Configuración de K4 | Fixture — E4.2 | **Antes del refuerzo: ningún test de conectividad ni de interfaz lo detectó.** I1 e I2 en verde: en Docker Desktop un contenedor sí alcanza `host.docker.internal:<puerto>`. Solo I6 se puso en rojo, de forma **indirecta** (la falla de Toxiproxy quedó fuera del camino). **Después del refuerzo: I2 lo detecta** (ver abajo). | antes: `../results/s4/20261201-175306-E4.2`; después: `../results/20261201-194602/s4-E4.2` |

### Refuerzo de X5 (defecto no detectado → nuevo oráculo → nueva corrida)

- **Por qué no se detectaba**: los oráculos de I1/I2 miran el resultado (usuario creado, membresía), no **por dónde** cruzó la interacción. Con la dirección equivocada, el resultado es el mismo.
- **Refuerzo**: en `S4KeycloakIdpTest.i2` se añadió un oráculo **en el conector**. Se lee el *access log* del IdP y se exige que el `POST /realms/corp/protocol/openid-connect/token` venga de la IP de Toxiproxy, es decir, del *back-channel* interno.
- **Antes y después**:

| Corrida | E4.2 activo | I2 | Mensaje |
|---|---|---|---|
| `../results/s4/20261201-175306-E4.2` (antes del refuerzo) | sí | **PASS** | — |
| `../results/20261201-193625/s4` (después, sistema intacto) | no | **PASS** | `POST token llegó al IdP desde 172.24.0.2 (Toxiproxy=172.24.0.2)` |
| `../results/20261201-194602/s4-E4.2` (después, con el defecto) | sí | **FAIL** | `K4 (dos canales): el canje del código debe cruzar el back-channel interno ==> expected: <172.24.0.2> but was: <172.24.0.1>` |

### X2 en el lado consumidor (detectado solo por el proveedor): por qué no se refuerza allí

`keycloak-admin-client` no transforma los cuerpos: devuelve el JSON tal cual y envía lo que la UI le da. Un cambio de formato que el contrato y el cliente comparten no puede romper al cliente.
El contrato *consumer-driven* lo detecta **donde importa**, en el proveedor (C1b, C4), y el mensaje nombra la ruta JSON.
El hallazgo útil es otro: el proveedor **acepta** `"domains": ["x"]` en la entrada (C3, C7 en verde) pero **responde** objetos. Es una asimetría de la interfaz que la documentación no menciona; va a REQ-13 §8 como observación **O-3**.

## 4. Lo que cada sub-estructura no puede mostrar (cierre del laboratorio §8)

| | S1 | S2 | S3 | S4 | Flujos B# |
|---|---|---|---|---|---|
| Conector | K1 (JDBC/JPA), con Toxiproxy | K2 (HTTP), por contrato | K3 (SMTP), con Toxiproxy | K4 (OIDC, dos canales) | K2, K3, K1, K4 |
| La otra parte | PostgreSQL real | *Stub* del contrato (consumidor) / Keycloak real (proveedor) | Mailpit (con *chaos*) | 2.º Keycloak como IdP | Todas, integradas |
| Oráculo | JDBC propio | El contrato (tipo + reglas) | Buzón + `ORG_INVITATION` | BD + página + *access log* del IdP | Buzón + BD + Admin REST + página |
| Qué mostró romperlo | Límites solo en la BD → 500 (H-1); carrera → 500 (H-2); BD sin respuesta → petición colgada (H-3); dirección fija → otra BD (E0.1) | Cambios de un lado se detectan sin el otro (X1, X2); contrato en papel con 3 errores; sin *timeout* en el consumidor (H-8) | Envío síncrono acotado; correo enviado sin invitación guardada (H-4); dos límites para la misma URL (H-5) | El emisor sigue al canal del navegador; vincular un dominio al IdP bloquea a usuarios ajenos e invitados (H-6, H-7); la dirección equivocada pasaba inadvertida (X5) | El flujo principal deja una membresía `MANAGED` no documentada (H-9); fallas en K3/K1 sin datos a medias |
| Qué **no** puede mostrar | Varias réplicas (K5); migraciones con datos; carga sostenida; otras configuraciones del pool | Si la **UI** muestra bien los datos (no se renderizan componentes); paginación con muchos datos; permisos por rol; persistencia real (lo cubre S1) | TLS/STARTTLS, autenticación SMTP, rechazos por políticas de un MTA real, colas y reintentos, entregabilidad | IdP comerciales (otros *claims*, rotación de claves), SAML, *hostname* fijo con TLS, *logout* por *back-channel*, `userinfo` | Carga, réplicas, navegadores distintos de Chromium, vencimiento real de invitaciones, aceptación de un usuario existente, membresía `MANAGED` por IdP |

## 5. Verificación de los criterios de aceptación

| Criterio | Evidencia | Estado |
|---|---|---|
| Matrices de cobertura generadas con un script desde los logs y estadísticas de la corrida final (script y salida en `results/`) | `../scripts/cobertura.py` → `../results/20261201-193625/cobertura.md` (copia en `../results/cobertura-final.md`) | ✅ |
| ≥ 3 defectos con tabla defecto → tests que lo detectan; los no detectados, con su refuerzo y nueva corrida | 6 defectos (X1a, X1b, X2, X3, X4, X5), §3. X5 no se detectaba: refuerzo en I2 y corridas antes/después. X2 no se detecta del lado consumidor: explicado (§3). | ✅ |
| Análisis: qué no puede mostrar cada sub-estructura (cierre del lab §8) | §4 | ✅ |
