# REQ-04 — Diseño de casos derivados de los contratos (PDF Delivery 2 §3.3)

Equipo F · 2026-12-01 · Alimenta la **sección 5** del documento `team-F-p2` (REQ-13).
Los casos se derivan de las cláusulas de [`contratos-REQ-03.md`](contratos-REQ-03.md) **antes** de implementarlos.
Los IDs son **definitivos**: cada test de REQ-06…REQ-10 lleva su ID en el nombre o en `@DisplayName` (regla 8 de `../CLAUDE.md`).

Convenciones:
- **Oráculo** (regla 5): `JDBC` = conexión propia del test a PostgreSQL; `Mailpit` = API REST del buzón; `IdP` = Admin REST del 2.º Keycloak; `Contrato` = `../contracts/organizations-api.json`; `UI` = lo que muestra el navegador.
  Si el esperado dice "0 filas nuevas", se mide con `COUNT(*)` antes y después **por ID o por nombre único del test**.
- **Prioridad**: **P1** cubre los mínimos del PDF y va primero. **P2** completa contratos y riesgos si alcanza el tiempo antes del 4-dic.
- **Esperado = contrato**. Ningún esperado es "lo que haga el sistema". Si la observación lo contradice, el test queda en FAIL y se registra un hallazgo `H-#` (regla 7 de "hecho").

## 1. Ajustes respecto de los candidatos de `../requirements/REQ-04-diseno-casos.md`

| Cambio | Motivo (fuente) |
|---|---|
| Los nombres con espacios o no ASCII se crean **con un `alias` explícito** y sin espacios (D3, D5…) | Si no se envía alias, el alias toma el valor del nombre, y el alias no admite espacios: `Organización Ñandú ✓` sin alias da 400 por el alias, no por la BD (`managing-organization.adoc:44`; `OrganizationsValidation.java:27`). Ese comportamiento queda probado aparte en **D6**. |
| El antiguo "D6 description/redirectUrl" se separa en **D7** (description), **D8** (redirectUrl) y **D9** (alias) | Un límite por caso permite saber cuál falló |
| La antigua "D9 falla" se separa en **D13** (BD no responde) y **D14** (conexión cortada) | El PDF pide distinguir "una parte que no responde" de "una conexión cortada" |
| Nuevos **D10** (dominio compartido) y **D15** (membresía por la API) | Cláusulas K1-08 y K1-10 de REQ-03 |
| M4–M6 se renumeran: M4 negativo, M5 email inválido, **M6** SMTP falla, **M7** SMTP no responde, **M8** límite cruzado | Una cláusula por caso (K3-04…K3-09) |
| Nuevos **I3** (dominio ajeno sin *review profile*), **I5** (email no verificado), **I7** (invitación + broker); el IdP caído pasa a **I6** | K4-03, K4-05, K4-06 son comportamientos documentados distintos del I4 original |
| C# se concreta en **C1…C8**; los errores en **A1…A3** | Una interacción del contrato por caso |
| **B4** (opcional): falla del SMTP dentro del flujo principal | Muestra cómo se propaga una falla de K3 hasta el administrador |

## 2. Tabla de diseño

### S1 — Keycloak ↔ PostgreSQL (K1). Driver: cliente HTTP admin (Java). Oráculo: JDBC.

| ID | Sub-est. | Conector | Aspecto | Técnica | Entradas | Resultado esperado | Cláusula | Prio. |
|---|---|---|---|---|---|---|---|---|
| D1 | S1 | K1 | Conectividad | *Smoke*: intercambio mínimo | Keycloak arrancado contra un PostgreSQL efímero | JDBC: existen `org`, `org_domain` y `org_invitation`, y `user_group_membership.membership_type` es NOT NULL | K1-01 | P1 |
| D2 | S1 | K2→K1 | Interfaz | Valores definidos de un lado y usados del otro | `POST` `{name:"acme-d2"}` sin alias | 201. JDBC: 1 fila `ORG` con `ALIAS='acme-d2'`, `ENABLED=true`, `REALM_ID` del realm del test; `GROUP_ID` existe en `KEYCLOAK_GROUP` con `TYPE=1` | K1-02, K1-03, K2-04 | P1 |
| D3 | S1 | K2→K1 | Datos | Valor límite que cruza el conector (en el límite) | `name` = 255 × `a`, `alias:"d3"` | 201. JDBC: `CHAR_LENGTH(NAME)=255` y texto idéntico | K1-04 | P1 |
| D4 | S1 | K2→K1 | Datos | Valor límite (fuera del límite) | `name` = 256 × `a`, `alias:"d4"` | **400** `{errorMessage}`. JDBC: 0 filas nuevas en `ORG` y en `KEYCLOAK_GROUP` de tipo organización | K1-05 | P1 |
| D5 | S1 | K2→K1→K2 | Datos | Ida y vuelta (codificación) | `name:"Organización Ñandú ✓"`, `alias:"nandu-d5"`, `description:"Descripción — prueba ✓ ü"` | 201. `GET` y JDBC devuelven exactamente los mismos textos (comparación por *code points*) | K1-09 | P1 |
| D6 | S1 | K2→K1 | Interfaz | Clase inválida (partición de equivalencia) | `{name:"Acme Corp"}` sin alias (el nombre tiene un espacio) | **400** `{errorMessage}` sobre el alias. JDBC: 0 filas nuevas | K1-03, K2-05 | P2 |
| D7 | S1 | K2→K1 | Datos | Valor límite (4000 / 4001) | `description` de 4000 y de 4001 caracteres (`alias` d7a/d7b) | 4000 → 201 y `CHAR_LENGTH(DESCRIPTION)=4000`. 4001 → **400** y 0 filas nuevas | K1-04, K1-05 | P2 |
| D8 | S1 | K2→K1 | Datos | Valor límite (2048 / 2049) | `redirectUrl` = `https://acme.test/` + relleno hasta 2048 y hasta 2049 | 2048 → 201 y `CHAR_LENGTH(REDIRECT_URL)=2048`. 2049 → **400** y 0 filas nuevas | K1-04, K1-05 | P2 |
| D9 | S1 | K2→K1 | Datos | Valor límite (255 / 256) en un campo con restricción única | `alias` de 255 y de 256 caracteres | 255 → 201 y `CHAR_LENGTH(ALIAS)=255`. 256 → **400** y 0 filas nuevas | K1-04, K1-05 | P2 |
| D10 | S1 | K2→K1 | Datos / error | Regla documentada que el esquema no impone | Org A con dominio `d10.test`; luego `POST` de la org B con dominio `d10.test` | B → **400**. JDBC: `ORG_DOMAIN` tiene exactamente 1 fila `NAME='d10.test'`, con `ORG_ID` = A | K1-08 | P2 |
| D11 | S1 | K2→K1 | Manejo de error | Duplicado secuencial | `POST {name:"dup-d11"}` dos veces | 1.º 201; 2.º **409** `{errorMessage}`. JDBC: 1 fila con ese nombre | K1-06, K2-07 | P1 |
| D12 | S1 | K2→K1 | Tiempo / concurrencia | Carrera forzada en cada corrida (barrera de N=10 hilos) | 10 `POST {name:"race-d12"}` simultáneos | JDBC: **exactamente 1** fila. Respuestas: exactamente un 201, el resto 409, **ningún 5xx** | K1-07 | P1 |
| D13 | S1 | K1 | Falla: parte que no responde | Toxiproxy entre Keycloak y PostgreSQL, *toxic* `timeout` | Con el *toxic* activo, `POST {name:"d13"}` | 5xx en **≤ 30 s** (la petición no se cuelga). Al quitar el *toxic*: `GET` vuelve a 200 y JDBC muestra 0 filas `d13` y 0 grupos de organización huérfanos | K1-12 | P1 |
| D14 | S1 | K1 | Falla: conexión cortada | Toxiproxy `reset_peer` | Con el *toxic* activo, `POST {name:"d14"}` | 5xx en ≤ 30 s. Tras quitar el *toxic*: sin filas parciales (ni `ORG` sin grupo ni grupo de organización sin `ORG`) | K1-12 | P1 |
| D15 | S1 | K2→K1 | Interfaz | Valores definidos de un lado y usados del otro | Usuario existente; `POST …/members` con su id; repetir | 1.º 201: JDBC con 1 fila en `USER_GROUP_MEMBERSHIP`, `GROUP_ID = ORG.GROUP_ID` y `MEMBERSHIP_TYPE='UNMANAGED'`. 2.º **409** y sigue 1 fila | K1-10, K2-09 | P2 |

### S3 — Keycloak ↔ SMTP/Mailpit (K3, +K1). Driver: cliente HTTP admin. Oráculo: Mailpit + JDBC.

| ID | Sub-est. | Conector | Aspecto | Técnica | Entradas | Resultado esperado | Cláusula | Prio. |
|---|---|---|---|---|---|---|---|---|
| M1 | S3 | K3 | Conectividad | *Smoke*: intercambio mínimo | `POST …/members/invite-user` con `email=m1@acme.test` | 204. Mailpit: **exactamente 1** mensaje, `To: m1@acme.test` | K3-01, K2-10 | P1 |
| M2 | S3 | K3+K1 | Datos | Oráculo al otro lado del conector (normalización) | `email="  M2.User@ACME.test "` | 204. Mailpit: destinatario `m2.user@acme.test`. JDBC: `ORG_INVITATION.EMAIL='m2.user@acme.test'` (1 fila) | K3-02, K1-11 | P1 |
| M3 | S3 | K3+K1 | Interfaz | Valores definidos de un lado y usados del otro | (a) email sin usuario; (b) `invite-existing-user` con el id de un usuario existente | En ambos, el enlace del cuerpo del correo es **igual** a `ORG_INVITATION.INVITE_LINK`. (a) lleva a la página de **registro**; (b) lleva a la **confirmación** de membresía (Playwright abre el enlace y ve el formulario correspondiente) | K3-03, K2-11 | P2 |
| M4 | S3 | K3 | Interfaz (negativo) | Caso negativo | (a) invitar dos veces a `m4@acme.test`; (b) invitar a alguien que ya es miembro | (a) 2.º → **409** y Mailpit sigue con 1 mensaje. (b) **409** y 0 mensajes | K3-04, K1-11 | P1 |
| M5 | S3 | K3 | Interfaz (negativo) | Clase inválida | `email="no-es-email"` | **400**. Mailpit: 0 mensajes. JDBC: 0 filas en `ORG_INVITATION` | K3-05 | P2 |
| M6 | S3 | K3+K1 | Falla: la parte falla | Mailpit detenido (`stop` del contenedor) | Invitar a `m6@acme.test`; luego reiniciar Mailpit y reintentar | 1.º: **500** `{"errorMessage":"Failed to send invite email"}`; JDBC: **0** filas en `ORG_INVITATION` para `m6@acme.test`. Reintento: **204** y 1 mensaje (no 409) | K3-06, K3-07 | P1 |
| M7 | S3 | K3 | Falla / tiempo: la parte no responde | Toxiproxy delante de Mailpit, *toxic* `timeout`; `timeout`, `connectionTimeout` y `writeTimeout` del realm a 2000 ms | Invitar a `m7@acme.test` | **500** en **≤ 7 s** (2 s + 5 s de margen), medido en el cliente. Mailpit: 0 mensajes | K3-08 | P1 |
| M8 | S3 | K3+K1 | Datos | Límite que cruza dos conectores | Org con `redirectUrl` de 2048 caracteres, registrada como *redirect URI* válida del cliente `account`; invitar sin `client_id` | O bien 204, 1 correo y `CHAR_LENGTH(INVITE_LINK) ≤ 2048`, o bien rechazo con **0 correos y 0 filas**. **Nunca** un correo enviado sin su fila (hipótesis) | K3-09, K1-04 | P2 |

### S4 — Keycloak ↔ IdP OIDC (K4, +K1, +K3). Driver: Playwright. Oráculo: JDBC del consumidor + Admin REST del IdP + UI.

Configuración común: realm consumidor con la organización `acme` (dominio `acme.test`), IdP OIDC `corp` vinculado con *auto-membership* activado y membresía `UNMANAGED`, *review profile* activado (salvo que el caso diga otra cosa). El IdP es un 2.º contenedor Keycloak con el realm `corp` y sus usuarios.

| ID | Sub-est. | Conector | Aspecto | Técnica | Entradas | Resultado esperado | Cláusula | Prio. |
|---|---|---|---|---|---|---|---|---|
| I1 | S4 | K4 | Conectividad | *Smoke* | Crear el IdP desde la URL de descubrimiento del 2.º Keycloak (alias de red); abrir el login del consumidor y pulsar `corp` | IdP creado. El navegador llega al `authorization_endpoint` del **host del IdP** (formulario de login del realm `corp`) | K4-01 | P1 |
| I2 | S4 | K4+K1 | Interfaz | Escenario feliz | Usuario `ana@acme.test`, `email_verified=true` en el IdP; login por broker | El navegador vuelve autenticado al consumidor. JDBC: 1 usuario `ana@acme.test` y 1 fila en `USER_GROUP_MEMBERSHIP` con el grupo de `acme` y `MEMBERSHIP_TYPE='UNMANAGED'` | K4-02, K1-10 | P1 |
| I3 | S4 | K4+K1 | Interfaz / datos | Regla documentada (dominio que no coincide) | `bob@otra.test` (verificado), *review profile* desactivado | El login termina. JDBC: el usuario existe y tiene **0** membresías en `acme` | K4-03 | P2 |
| I4 | S4 | K4+K1 | Interfaz / datos | Validación en la revisión de perfil | `ana2@acme.test`; en *review profile* se cambia el email a `ana2@otra.test` | UI: "Email domain does not match any domain from the organization". JDBC: 0 usuarios `ana2@otra.test` y 0 membresías nuevas | K4-04 | P1 |
| I5 | S4 | K4+K3+K1 | Interfaz | Regla documentada (email no verificado) | `carl@acme.test` con `email_verified=false` y *Trust Email* activo | UI: página de verificación de email. Mailpit: 1 correo de verificación para `carl@acme.test`. JDBC: 0 membresías antes de seguir el enlace y 1 después | K4-05 | P2 |
| I6 | S4 | K4 | Falla: la parte cae en el *back-channel* | Playwright retiene la redirección de vuelta al consumidor (`page.route`), se pausa el contenedor del IdP y se libera la redirección | Login de `dora@acme.test` | UI: página de error del consumidor en **≤ 5 s + 10 s de margen** (`socket-timeout` por defecto). JDBC: 0 usuarios `dora@acme.test` y 0 membresías | K4-07, K4-08 | P1 |
| I7 | S4 | K4+K3+K1 | Interfaz | Regla documentada (la invitación prevalece) | Invitar a `dan@otra.test` (dominio ajeno); `dan@otra.test` entra por `corp` | JDBC: 1 membresía `UNMANAGED` en `acme` y 0 filas en `ORG_INVITATION` para `dan@otra.test` | K4-06, K1-11 | P2 |

### S2 — contrato `keycloak-admin-client` ↔ Admin REST (K2). Consumidor: vitest con el cliente real contra un *stub* generado del contrato. Proveedor: *replay* de las interacciones contra el Keycloak del contenedor.

Técnica común: contrato *consumer-driven*; comparación **por tipo** (string/number/boolean/array/object) más **reglas** (códigos exactos, cabecera `Location` con el patrón `…/organizations/{uuid}`, `errorMessage` string no vacío). Cada caso C#/A# se verifica **en ambos lados**.

| ID | Sub-est. | Conector | Aspecto | Técnica | Entradas | Resultado esperado (ambos lados) | Cláusula | Prio. |
|---|---|---|---|---|---|---|---|---|
| C1 | S2 | K2 | Conectividad | Contrato (interacción mínima) | `find()` sobre un realm sin organizaciones | 200 `[]`. Consumidor: devuelve un *array* vacío | K2-01 | P1 |
| C2 | S2 | K2 | Interfaz | Contrato | `count()` | 200, número | K2-02 | P2 |
| C3 | S2 | K2 | Interfaz | Contrato | `create({name, alias, domains:[{name}]})` | 201 con `Location` que cumple el patrón. Consumidor: devuelve `{id}` igual al último segmento | K2-04 | P1 |
| C4 | S2 | K2 | Datos | Contrato (tipos de los campos) | `findOne({id})` existente; `findOne` con un id inexistente | Existente: 200 con `id`, `name`, `alias` (string), `enabled` (boolean), `domains` (*array* de `{name: string, verified: boolean}`). Inexistente: 404 y el consumidor devuelve `null` (corregido tras ejecutar; ver REQ-09) | K2-03, K2-15 | P1 |
| C5 | S2 | K2 | Interfaz / formato | Contrato (tipo de contenido) | `invite({orgId, clientId}, FormData{email, firstName, lastName})` e `inviteExistingUser(FormData{id})` | Petición `multipart/form-data` con esos campos y `client_id` en la *query*. Proveedor: **204** (si responde 415, hallazgo **PC-2**) | K2-10, K2-11, K2-13 | P1 |
| C6 | S2 | K2 | Interfaz | Contrato (ruta) | `listInvitations({orgId})`; además, en el proveedor, la ruta documentada `/orgs/{orgId}/invitations` | `…/organizations/{orgId}/invitations` → 200 *array* (`email`, `status`). La ruta `/orgs/…` → 404 (confirma **PC-3**) | K2-12, K2-17 | P2 |
| C7 | S2 | K2 | Interfaz | Contrato | `update({id}, rep)` y `delById({id})` | 204 y 204 | K2-06, K2-08 | P2 |
| C8 | S2 | K2 | Interfaz / formato | Contrato | `addMember({orgId, userId})` (cuerpo = id como texto) | 201 | K2-09 | P2 |
| A1 | S2 | K2 | Manejo de error | Contrato de error | `create({name:"a1", alias:"*"})` | 400 `{errorMessage: string}`. Consumidor: `NetworkError` con ese `message` | K2-05, K2-14 | P1 |
| A2 | S2 | K2 | Manejo de error | Contrato de error (código no declarado) | `create` dos veces con el mismo nombre | 409 `{errorMessage: string}` (confronta **PC-1**) | K2-07, K2-14 | P1 |
| A3 | S2 | K2 | Manejo de error | Contrato de error | `update` renombrando a un nombre existente | 409 `{errorMessage}` | K2-06, K2-14 | P2 |
| C-T | S2 | K2 | Falla / tiempo: la parte no responde (lado consumidor) | *Stub* con un `fetch` que nunca responde (como E4.1 del laboratorio) | `find()` con el cliente configurado **como lo crea la Admin UI** (sin `timeout`) | El consumidor rechaza en **≤ 10 s**. **Hipótesis: hoy no se cumple** (la promesa no se resuelve) → hallazgo **PC-6** | K2-16 | P1 |

### Flujos de negocio (≥ 3 componentes). Driver: Playwright + `keycloak-admin-client`. Oráculo: JDBC + Mailpit + UI.

| ID | Sub-est. | Conectores | Aspecto | Técnica | Entradas | Resultado esperado | Cláusula | Prio. |
|---|---|---|---|---|---|---|---|---|
| B1 | Flujo (cliente admin, Keycloak, PostgreSQL, SMTP, navegador) | K2, K3, K1 | Negocio | **Escenario principal** | El admin crea la org `flujo-b1` → invita a `eva@acme.test` (sin usuario) → Playwright abre el enlace del correo → se registra con el mismo email | Mailpit: **1** correo. UI: registro completado. JDBC: usuario `eva@acme.test`, 1 membresía `UNMANAGED` en `flujo-b1` y **0** filas en `ORG_INVITATION` para `eva@acme.test` | K1-10, K1-11, K3-01, K3-03 | P1 |
| B2 | Flujo (navegador, Keycloak, IdP, PostgreSQL) | K4, K1 | Negocio | **Flujo de error** (configuración fijada como en S4) | `eve@acme.test` entra por `corp` y en *review profile* cambia el email a `eve@otra.test` | UI: mensaje de error de dominio, el usuario no entra. JDBC: 0 usuarios `eve@otra.test` y 0 membresías en la org | K4-04 | P1 |
| B3 | Flujo (cliente admin, Keycloak, PostgreSQL, SMTP, navegador) | K2, K3, K1 | Negocio | Flujo de error alterno | Invitar a `fer@acme.test` → el admin borra la invitación (`DELETE …/invitations/{id}`) → Playwright abre el enlace del correo | UI: "The link you clicked is no longer valid…" (`staleInviteOrgLink`, **[Suposición]** `themes/.../messages_en.properties:606`). JDBC: 0 membresías | K1-11, K3-03 | P2 |
| B4 | Flujo (cliente admin, Keycloak, PostgreSQL, SMTP, navegador) | K2, K3, K1 | Negocio | Falla en una parte dentro del flujo (la parte no responde) | Como B1, pero el SMTP no responde (Toxiproxy `timeout`, *timeouts* del realm 2 s) en el paso "invitar"; luego restaurar, reintentar y completar el registro | Admin: 500 "Failed to send invite email" en ≤ 7 s y 0 invitaciones; tras restaurar: reintento 204, 1 correo, registro y 1 membresía `UNMANAGED` | K3-06, K3-07, K3-08, K1-10 | P2 |
| B5 | Flujo (navegador, Keycloak, PostgreSQL, SMTP) | K1 (+K3) | Negocio | Falla en una parte dentro del flujo (BD caída al aceptar); **último test** | Invitar a `hal@acme.test`, abrir el enlace, llenar el registro y deshabilitar el proxy de K1 justo antes de enviarlo | Error visible en ≤ 30 s; al restaurar: sin usuario ni membresía a medias; la invitación sigue pendiente | K1-12 | P2 |

**Variantes ejecutadas** (comparten la cláusula del caso base; el runner de REQ-11 las acepta como variantes): `D14[reset_peer]`, `D14[bd_caida]`; `M6[rechaza]`, `M6[no_esta]`, `M6[conexion_cortada]`; `C1b`, `C4b`, `C5b`, `C6b`, `C7b` (REQ-09); `C-T.fix` (demostración de la corrección de C-T, no es un caso del contrato).
**B4 y B5** (2026-12-01, REQ-10): B4 pasa de "Mailpit detenido" a "SMTP sin respuesta" (cubre también el B5 de la especificación de REQ-10), y B5 es nuevo (el B4 de la especificación de REQ-10: BD caída al aceptar).

## 3. Mínimos del PDF §3.3 con los IDs definitivos

| Exigencia | Casos | ¿Cubierto con P1? |
|---|---|---|
| Prueba de conectividad para **cada** conector | K1: **D1**; K2: **C1**; K3: **M1**; K4: **I1** (K5 es residual, sin caso) | ✅ |
| Interfaz y datos, **incluidos valores límite que cruzan un conector** | D2, **D3/D4** (255/256), D5, D7–D9, M2, M3, M8, I2–I5, C3–C5 | ✅ (D2, D3, D4, D5, M2, I2, I4) |
| Contrato en un conector, verificado **en ambos lados** | **K2**: C1–C8, A1–A3, C-T (consumidor vitest + proveedor *replay*) | ✅ |
| Inyección de **≥ 3 fallas**: parte que falla, parte que no responde, conexión cortada | Parte que falla: **M6** (SMTP detenido), **I6** (IdP pausado). No responde: **D13** (BD), **M7** (SMTP), **C-T** (Keycloak, lado consumidor). Conexión cortada: **D14** (`reset_peer`) | ✅ 6 fallas en P1: D13, D14, M6, M7, I6, C-T |
| **Dos flujos** que crucen ≥ 3 componentes: principal y de error | **B1** (cliente admin, Keycloak, PostgreSQL, SMTP + navegador), **B2** (navegador, Keycloak, IdP, PostgreSQL) | ✅ |
| Cada caso con ID, sub-estructura, conector, aspecto, técnica, entradas y resultado esperado | Columnas de §2 (+ cláusula y prioridad) | ✅ |

**Nota sobre "conexión cortada"**: D14 es P1 para que los tres tipos de falla del PDF estén en el núcleo. Comparte el Toxiproxy de D13, así que el costo extra es un *toxic* distinto.

## 4. Trazabilidad cláusula → casos (cada cláusula de REQ-03 tiene ≥ 1 caso)

| Cláusula | Casos | | Cláusula | Casos |
|---|---|---|---|---|
| K1-01 | D1 | | K2-10 | C5, M1 |
| K1-02 | D2 | | K2-11 | C5, M3 |
| K1-03 | D2, D6 | | K2-12 | C6 |
| K1-04 | D3, D7, D8, D9, M8 | | K2-13 | C5 |
| K1-05 | D4, D7, D8, D9 | | K2-14 | A1, A2, A3 |
| K1-06 | D11 | | K2-15 | C4 |
| K1-07 | D12 | | K2-16 | C-T |
| K1-08 | D10 | | K2-17 | C6 |
| K1-09 | D5 | | K3-01 | M1, B1 |
| K1-10 | D15, I2, B1 | | K3-02 | M2 |
| K1-11 | M2, M4, I7, B1, B3 | | K3-03 | M3, B1, B3 |
| K1-12 | D13, D14, B5 | | K3-04 | M4 |
| K2-01 | C1 | | K3-05 | M5 |
| K2-02 | C2 | | K3-06 | M6, B4 |
| K2-03 | C4 | | K3-07 | M6, B4 |
| K2-04 | C3, D2 | | K3-08 | M7 |
| K2-05 | A1, D6 | | K3-09 | M8 |
| K2-06 | C7, A3 | | K4-01 | I1 |
| K2-07 | A2, D11 | | K4-02 | I2 |
| K2-08 | C7 | | K4-03 | I3 |
| K2-09 | C8, D15 | | K4-04 | I4, B2 |
| | | | K4-05 | I5 |
| | | | K4-06 | I7 |
| | | | K4-07 | I6 |
| | | | K4-08 | I6 |

46 cláusulas, 46 con caso. Total: **47 casos** (D 15, M 8, I 7, C/A 12, B 5; B5 añadido en REQ-10), de los cuales **27 son P1**: D1–D5, D11–D14, M1, M2, M4, M6, M7, I1, I2, I4, I6, C1, C3, C4, C5, A1, A2, C-T, B1, B2.

## 5. Aislamiento de los datos de prueba (lo implementa REQ-05)

- **Realm nuevo por clase de test** (`s1-<uuid>`, `s3-<uuid>`…), borrado al terminar. Las organizaciones, usuarios, IdP e invitaciones de una clase no existen en otra.
- **Nombres únicos por caso** (`dup-d11`, `race-d12`, `m6@acme.test`…). El oráculo filtra **por ID o por esos nombres**, nunca por "la última fila".
- **Buzón vaciado** antes de cada test de S3/S4/B# (`DELETE /api/v1/messages` de Mailpit), y el oráculo filtra además por destinatario.
- **`ROLLBACK` no sirve**: Keycloak y el oráculo JDBC usan conexiones distintas con *commit* (laboratorio §3.3). La limpieza es explícita: se borra el realm.
- Los tests con fallas (D13, D14, M6, M7, I6, C-T) **restauran** la parte o quitan el *toxic* en un `finally`, y comprueban que el servicio vuelve antes de terminar.

## 6. Experimentos "romper a propósito" previstos (regla 6; se ejecutan en REQ-06…REQ-10)

| ID | Sub-est. | Qué se rompe | Qué test debería ponerse en rojo |
|---|---|---|---|
| E1.1 | S1 | Puerto fijo `localhost:5432` en lugar del puerto mapeado | Todos los de S1 (falla el *fixture*) |
| E1.2 | S1 | Quitar `UK_ORG_NAME` en una copia del changelog | D12 (más de 1 fila bajo carrera) |
| E3.1 | S3 | Oráculo que mira solo la respuesta HTTP, sin Mailpit | M2 deja de detectar una normalización rota → muestra el valor del oráculo al otro lado |
| E3.2 | S3 | `timeout` SMTP del realm a 30 s | M7 (supera 7 s) |
| E4.1 | S4 | Quitar el dominio de la organización | I4/B2 (el validador deja de rechazar) |
| E2.1 | S2 | Renombrar `alias` → `slug` solo en el contrato | C3/C4, en el lado proveedor |
| E2.2 | S2 | Configurar `timeout: 5000` en el cliente | C-T pasa a verde: confirma que el defecto es la falta de `timeout` |

Los defectos para la adecuación (§3.5, `X#`) se definen en REQ-12 y no se repiten aquí.

## 7. Verificación de los criterios de aceptación

| Criterio | Estado |
|---|---|
| Tabla final con las columnas exigidas + columna "cláusula" | ✅ §2 (ID, sub-estructura, conector, aspecto, técnica, entradas, resultado esperado, cláusula; + prioridad) |
| Todos los mínimos del PDF cubiertos con IDs definitivos | ✅ §3 |
| Ningún esperado es "lo que haga el sistema": sale del contrato | ✅ Cada esperado cita su cláusula. Las cláusulas **[Equipo]** se fijaron en REQ-03 antes de ejecutar nada. |
