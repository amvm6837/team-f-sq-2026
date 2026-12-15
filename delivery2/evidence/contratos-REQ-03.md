# REQ-03 — Estrategia de integración y contratos de los conectores (PDF Delivery 2 §3.2)

Equipo F · 2026-12-01 · Alimenta la **sección 4** del documento `team-F-p2` (REQ-13).
Depende de [`estructura-REQ-02.md`](estructura-REQ-02.md) (componentes, K1–K5, S1–S4).
Las rutas `archivo:línea` son relativas a `../../keycloak/` (copia local = `main@d22c7c58`).

## 0. Cómo leer las fuentes

Cada cláusula tiene una fuente. El orden de preferencia es el de `../requirements/REQ-03-estrategia-contratos.md`:

| Marca | Fuente | Peso |
|---|---|---|
| **[Doc]** | Documentación oficial: `docs/documentation/server_admin/...` o `docs/guides/...` | Contrato publicado |
| **[API]** | Interfaz publicada de la Admin REST: anotaciones `@APIResponse`/`@Consumes`/`@Path`, que generan el OpenAPI | Contrato publicado |
| **[DDL]** | Changelogs de Liquibase (`model/jpa/src/main/resources/META-INF/jpa-changelog-*.xml`) | Contrato del esquema |
| **[Cliente]** | Código del consumidor (`keycloak-admin-client`, Admin UI). En un contrato *consumer-driven* define lo que el consumidor necesita. | Lado consumidor |
| **[Suposición]** | **Solo** el código de producción del proveedor; no hay documento que lo respalde | **Suposición** (PDF §3.2) |
| **[Equipo]** | Nada lo documenta: el **equipo decide el esperado antes de ejecutar**. Si la observación lo contradice, es un hallazgo (REQ-13 §8) y el test conserva el esperado (regla 7 de "hecho"). | Decisión previa |

Cada cláusula lleva un ID (`K#-##`). La trazabilidad cláusula → caso está en [`diseno-casos-REQ-04.md`](diseno-casos-REQ-04.md) §4.

---

## 1. Estrategia: *bottom-up*

| Paso | Sub-estructura | Integra | Driver (llamador aún no integrado) | Sustitutos (fuera de la sub-estructura) | Oráculo |
|---|---|---|---|---|---|
| 1 | **S1** | Keycloak + PostgreSQL (K1) | Cliente HTTP del test (Java) sobre la Admin REST | — | Conexión JDBC propia del test, independiente de Keycloak |
| 2 | **S3** | + Mailpit (K3) | Cliente HTTP (invitaciones) | Mailpit en lugar del SMTP corporativo; Toxiproxy delante de Mailpit para fallas de red | API REST de Mailpit + JDBC |
| 3 | **S4** | + IdP (K4) | Playwright (navegador) | 2.º Keycloak como IdP corporativo | Estado en ambos realms/servidores (Admin REST del IdP + JDBC del consumidor) |
| 4 | **S2** | Admin UI/`keycloak-admin-client` ↔ Keycloak (K2), por contrato | Consumidor: vitest con el cliente real. Proveedor: cliente HTTP que reproduce las interacciones | Consumidor: *stub* del backend generado **desde el archivo de contrato** (`../contracts/organizations-api.json`). Proveedor: ninguno (Keycloak real) | Archivo de contrato compartido (comparación por tipo + reglas) |
| 5 | **Flujos B#** | K2, K1, K3 (y K4) | Playwright + `keycloak-admin-client` | Mailpit, IdP | JDBC + Mailpit + lo que ve el usuario |

**Por qué *bottom-up*** (igual que el laboratorio):
1. PostgreSQL es la dependencia de todos. Ninguna invitación, broker ni respuesta de la API tiene sentido si K1 no está verificado: un fallo en S3 podría venir de K1 y no de K3.
2. Cada paso añade **un** conector nuevo sobre una base ya verificada. Si el paso *n* falla, el defecto está en el conector *n* o en su interacción con los anteriores, no en todo el sistema a la vez.
3. Los flujos B# solo se ejecutan cuando cada conector pasó sus pruebas por separado. Así, un fallo en B# señala una **costura** entre conectores (p. ej. K3+K1 en la aceptación de la invitación).
4. *Top-down* exigiría *stubs* de Keycloak para probar la Admin UI primero. Eso contradice la regla 3 (sin mocks de Keycloak dentro de la sub-estructura); en S2 el *stub* solo aparece del lado consumidor de un contrato, que es lo que el PDF admite.

---

## 2. Contrato de K1 — Keycloak → PostgreSQL

**Operaciones**: Liquibase crea o migra el esquema al arrancar; JPA inserta, lee y borra en las tablas de organizaciones.
**Formato**: filas en las tablas de la interfaz (§3 de REQ-02).

| ID | Cláusula | Fuente |
|---|---|---|
| K1-01 | Al arrancar contra una BD vacía, Keycloak crea `ORG`, `ORG_DOMAIN` y `ORG_INVITATION`, y la columna `USER_GROUP_MEMBERSHIP.MEMBERSHIP_TYPE` (NOT NULL). | [DDL] `jpa-changelog-25.0.0.xml:99-134`; `jpa-changelog-26.0.0.xml:49-55`; `jpa-changelog-26.5.0.xml:183-209` |
| K1-02 | Crear una organización deja **1** fila en `ORG` con `ID`, `NAME`, `ALIAS`, `ENABLED`, `REALM_ID` y `GROUP_ID` no nulos. `GROUP_ID` apunta a una fila de `KEYCLOAK_GROUP` (grupo interno) y es único (`UK_ORG_GROUP`). | [DDL] `jpa-changelog-25.0.0.xml:100-119`, `jpa-changelog-26.0.0.xml:27`. Grupo interno de tipo organización (`KEYCLOAK_GROUP.TYPE = 1`): **[Suposición]** `JpaOrganizationProvider.java:136-140,1100-1101`; `server-spi/.../GroupModel.java:35` |
| K1-03 | Si no se envía alias, `ALIAS = NAME`. Si el nombre contiene caracteres prohibidos en el alias (espacio ASCII, control, `\`) y no se envía alias, la operación se rechaza y **no** se crea la fila. | [Doc] `docs/documentation/server_admin/topics/organizations/managing-organization.adoc:44`. Código 400: [API] `OrganizationsResource.java:100` |
| K1-04 | Límites del almacén: `ORG.NAME`, `ORG.ALIAS` y `ORG_DOMAIN.NAME` ≤ 255; `ORG.DESCRIPTION` ≤ 4000; `ORG.REDIRECT_URL` ≤ 2048; `ORG_INVITATION.INVITE_LINK` ≤ 2048. Un valor **en** el límite se almacena íntegro (`CHAR_LENGTH` = límite). | [DDL] `jpa-changelog-25.0.0.xml:113,116,125`; `jpa-changelog-26.0.0.xml:22,119`; `jpa-changelog-26.5.0.xml:208` |
| K1-05 | Un valor que **excede** un límite del almacén se rechaza con **400** `{errorMessage}` y **0 filas** nuevas: el error de la BD no llega al cliente como 500. | **[Equipo]**. No está documentado. La API solo declara 400 para datos inválidos ([API] `OrganizationsResource.java:100`) y ningún lado valida longitud (`OrganizationsValidation.java:33-48`, `JpaOrganizationProvider.java:104-127`). Si se observa 500, es un hallazgo. |
| K1-06 | `NAME` y `ALIAS` son únicos dentro del realm. Un segundo alta con el mismo nombre o alias se rechaza con **409** y queda **1** fila. | Unicidad: [Doc] `managing-organization.adoc:41,44`; [DDL] `UK_ORG_NAME` `jpa-changelog-25.0.0.xml:118`, `UK_ORG_ALIAS` `jpa-changelog-26.0.0.xml:28`. Código 409: **[Suposición]** `OrganizationsResource.java:121-122` (no está en `@APIResponses`, ver K2-07) |
| K1-07 | Bajo altas **concurrentes** con el mismo nombre: exactamente **1** fila en `ORG`, exactamente **una** respuesta 201 y el resto 409; ninguna 500. | **[Equipo]**. La unicidad es de [DDL] (`UK_ORG_NAME`), pero el *check-then-act* (`JpaOrganizationProvider.java:121-123`) solo traduce a 409 el caso secuencial. Qué responde la API cuando la BD rechaza la segunda inserción no está documentado. |
| K1-08 | Un dominio pertenece a una sola organización del realm. Asignar a la organización B un dominio de A se rechaza y no crea fila en `ORG_DOMAIN` para B. | [Doc] `managing-organization.adoc:50`. Código 400: **[Suposición]** `OrganizationAdapter.java:303-309` → `ModelValidationException` → 400 (alta: `OrganizationsResource.java:119-120`; actualización: `OrganizationResource.java:133-134`). **Ojo**: el [DDL] **no** lo impone (PK `(ID, NAME)`, `jpa-changelog-25.0.0.xml:121-133`). |
| K1-09 | El texto no ASCII (p. ej. `Organización Ñandú ✓`) cruza K2→K1→K2 sin pérdida: lo que se envía, lo que queda en la BD y lo que devuelve `GET` son idénticos. | **[Equipo]** (requisito del equipo, igual que D4 del laboratorio). La BD es UTF-8 por defecto en `postgres:17.6-alpine`. |
| K1-10 | Membresía = **1** fila en `USER_GROUP_MEMBERSHIP` con `GROUP_ID = ORG.GROUP_ID` y `MEMBERSHIP_TYPE` ∈ {`UNMANAGED`, `MANAGED`}. Agregar un usuario existente o aceptar una invitación produce `UNMANAGED`. | [DDL] `jpa-changelog-26.0.0.xml:49-55`; [Doc] `managing-members.adoc:30-53,111-113` |
| K1-11 | Invitar crea **1** fila en `ORG_INVITATION` por (organización, email) (`UK_ORG_INVITATION_EMAIL`) con `EMAIL`, `CREATED_AT` e `INVITE_LINK`. Al aceptar la invitación, la fila se **borra**. | [DDL] `jpa-changelog-26.5.0.xml:192-233`; [Doc] `managing-members.adoc:177` ("the invitation is automatically deleted") |
| K1-12 | **Falla en la parte o en el conector** (PostgreSQL detenido o conexión cortada): la Admin REST responde un **5xx en ≤ 30 s**, no se queda colgada, y tras restaurar la BD no quedan filas parciales (ninguna `ORG` sin su grupo, ningún grupo de organización sin su `ORG`). | **[Equipo]**. No hay cláusula publicada de tiempo ni de atomicidad. La transacción por petición es **[Suposición]**. |

**Límites de tiempo de K1**: no hay ninguno documentado para operaciones de organización; K1-12 fija el del equipo.
**Comportamiento de error**: K1-03, K1-05, K1-06, K1-07, K1-08, K1-12.

---

## 3. Contrato de K2 — `keycloak-admin-client` / Admin UI → Admin REST (organizaciones)

**Lado consumidor**: `js/libs/keycloak-admin-client/src/resources/organizations.ts` (usado por `js/apps/admin-ui`).
**Lado proveedor**: `services/.../organization/admin/resource/*.java`.
Base: `/admin/realms/{realm}/organizations` ([API] `RealmAdminResource.java:657-659`; [Cliente] `organizations.ts:45`).
El contrato se verificará en ambos lados con el archivo `../contracts/organizations-api.json` (REQ-09). **Contrato *consumer-driven***: solo entran las interacciones que el cliente real usa.

### 3.1 Operaciones y formatos

| ID | Operación (método del cliente → petición) | Petición | Respuesta esperada | Fuente |
|---|---|---|---|---|
| K2-01 | `find` → `GET /organizations` | query opcional (`search`, `first`, `max`…) | **200**, JSON *array* de `OrganizationRepresentation`; realm sin organizaciones → `[]` | [API] `OrganizationsResource.java:139-147`; [Cliente] `organizations.ts:54-60` |
| K2-02 | `count` → `GET /organizations/count` | — | **200**, número | [API] `OrganizationsResource.java:226-234`; [Cliente] `organizations.ts:62-68` |
| K2-03 | `findOne` → `GET /organizations/{id}` | `id` en la ruta | **200** `OrganizationRepresentation` (`id`, `name`, `alias`, `enabled`, `description`, `redirectUrl`, `domains[]` de `{name, verified}`, `attributes`). `id` inexistente → **404** y el cliente devuelve `null` (`catchNotFound`; corregido el 2026-12-01: la primera lectura decía `undefined` y el test consumidor mostró `null`, `agent.ts:299`) | [API] `OrganizationResource.java:78-85`; 404: **[Suposición]** `OrganizationsResource.java:209-211`; [Cliente] `organizations.ts:70-78`, `agent.ts:296-298`; campos: `core/.../OrganizationRepresentation.java:30-40` ↔ `defs/organizationRepresentation.ts:5-15` |
| K2-04 | `create` → `POST /organizations` | JSON `OrganizationRepresentation`, `content-type: application/json` | **201** con cabecera `Location: …/organizations/{id}`, de la que el cliente extrae `id` | 201: [API] `OrganizationsResource.java:99`; `Location`: **[Suposición]** `OrganizationsResource.java:118`; [Cliente] `organizations.ts:80-83`, `agent.ts:261-279` |
| K2-05 | `create` con datos inválidos (nombre en blanco, alias reservado `*` o con espacio, `redirectUrl` no válida) | JSON | **400** `{errorMessage}` | [API] `OrganizationsResource.java:100`; [Doc] `managing-organization.adoc:44` |
| K2-06 | `update` → `PUT /organizations/{id}` | JSON | **204**; renombrar a un nombre existente → **409** | [API] `OrganizationResource.java:110-118`; [Suposición] `OrganizationResource.java:122-125` |
| K2-07 | `create` con nombre duplicado | JSON | **409** `{errorMessage}` | **[Suposición]** `OrganizationsResource.java:121-122`. **Problema de contrato**: `@APIResponses` de `create` declara solo 201/400/403 (`OrganizationsResource.java:98-102`), mientras que `PUT` sí declara 409. |
| K2-08 | `delById` → `DELETE /organizations/{id}` | — | **204** | [API] `OrganizationResource.java:91-97` |
| K2-09 | `addMember` → `POST /organizations/{orgId}/members` | Cuerpo = id del usuario como texto (`payloadKey: "userId"`), `content-type: application/json` | **201**; ya es miembro → **409** | [API] `OrganizationMemberResource.java:93-105`; [Cliente] `organizations.ts:110-118`, `agent.ts:222-224` |
| K2-10 | `invite` → `POST /organizations/{orgId}/members/invite-user?client_id=` | `FormData` con `email`, `firstName`, `lastName`; el navegador lo envía como **`multipart/form-data`** | **204**; declarados también 400/403/409/500 | [Cliente] `organizations.ts:156-169`, `agent.ts:218-219`, `InviteMemberModal.tsx:34-38`; [API] `OrganizationMemberResource.java:131-150` |
| K2-11 | `inviteExistingUser` → `POST /organizations/{orgId}/members/invite-existing-user` | `FormData` con `id` | **204**; declarados 400/403/500 | [Cliente] `organizations.ts:170-181`; [API] `OrganizationMemberResource.java:154-169` |
| K2-12 | `listInvitations` → `GET /organizations/{orgId}/invitations` | — | **200**, *array* de invitaciones (`email`, `status` ∈ {PENDING, EXPIRED}) | [Cliente] `organizations.ts:218-225`; [Doc] `managing-members.adoc:132-137,169-175` |

### 3.2 Cláusulas transversales

| ID | Cláusula | Fuente |
|---|---|---|
| K2-13 | **Tipo de contenido de `invite-user`/`invite-existing-user`**: el proveedor acepta lo que envía el consumidor real (`multipart/form-data`) y responde 204. | **[Equipo]** (contrato *consumer-driven*). **Problema de contrato en papel**: el proveedor declara `@Consumes(MediaType.APPLICATION_FORM_URLENCODED)` (`OrganizationMemberResource.java:133,156`) y el consumidor envía `FormData` sin fijar `content-type` (`agent.ts:218-219,229-234`). Si el proveedor responde 415, es un hallazgo. |
| K2-14 | **Forma de error**: toda respuesta 4xx/5xx de estas rutas lleva un cuerpo JSON con `errorMessage` (string); el consumidor lo usa como mensaje del `NetworkError`. | **[Suposición]** proveedor: `services/.../ErrorResponse.java:46-50`, `core/.../ErrorRepresentation.java:27`. [Cliente] `utils/fetchWithError.ts:1,18-28`. No está en la documentación. |
| K2-15 | **Nombres de campo y tipos**: `alias` (string), `domains` (*array* de objetos `{name, verified}`), `enabled` (boolean). Un cambio de nombre o de formato en un solo lado rompe el contrato. | [Cliente] `defs/organizationRepresentation.ts:5-15`, `defs/organizationDomainRepresentation.ts`; [API] esquema `OrganizationRepresentation` |
| K2-16 | **Tiempo**: si el proveedor no responde, el consumidor reporta un error en **≤ 10 s** y no se queda esperando para siempre. | **[Equipo]**. Nada lo documenta en ninguno de los dos lados. El cliente solo aborta si se configura `timeout` (`agent.ts:250-254`, `client.ts:35,86,130`) y la Admin UI lo crea **sin** `timeout` (`admin-client.tsx:27-29`). **Hipótesis**: hoy no se cumple (E4.1/B5 del laboratorio). |
| K2-17 | **Ruta de las invitaciones**: la ruta publicada es `/admin/realms/{realm}/organizations/{orgId}/invitations`. | [API] `RealmAdminResource.java:657`, `OrganizationResource.java:143`. **Problema de contrato**: la documentación dice `/admin/realms/{realm}/orgs/{orgId}/invitations` (`managing-members.adoc:183-186`), una ruta que no existe en el proveedor. |

**Límites de tiempo de K2**: solo K2-16 ([Equipo]).
**Comportamiento de error**: K2-03 (404), K2-05 (400), K2-06/K2-07/K2-09 (409), K2-14 (forma).

---

## 4. Contrato de K3 — Keycloak → servidor SMTP

**Mensaje**: correo de invitación (plantilla `org-invite`) enviado de forma **síncrona** durante `POST …/members/invite-user` o `…/invite-existing-user`.
**Configuración**: `smtpServer` del realm (`host`, `port`, `from`, `timeout`, `connectionTimeout`, `writeTimeout`).

| ID | Cláusula | Fuente |
|---|---|---|
| K3-01 | Una invitación válida envía **exactamente un** correo al email invitado y la API responde 204. | [Doc] `managing-members.adoc:83-102` ("An administrator can email users to join an organization"); 204: [API] `OrganizationMemberResource.java:141` |
| K3-02 | El email se **normaliza** (espacios recortados, minúsculas) antes de usarse. El destinatario del correo y `ORG_INVITATION.EMAIL` coinciden con la forma normalizada. | **[Suposición]** `OrganizationInvitationResource.java:117` |
| K3-03 | El correo contiene un enlace que lleva a **registro** si no existe un usuario con ese email, o a **confirmar la membresía** si existe. El enlace del correo es el mismo que queda en `ORG_INVITATION.INVITE_LINK`. | Destino: [Doc] `managing-members.adoc:100-109`. Igualdad con `INVITE_LINK`: **[Suposición]** `OrganizationInvitationResource.java:195-198,204` |
| K3-04 | Si el email ya tiene una invitación pendiente o ya es miembro: **409** y **0** correos nuevos. | 409: [API] `OrganizationMemberResource.java:144`. Motivos: **[Suposición]** `OrganizationInvitationResource.java:128-141`. Una invitación por (org, email): [DDL] `UK_ORG_INVITATION_EMAIL` |
| K3-05 | Email ausente o con formato inválido: **400** y **0** correos. | 400: [API] `OrganizationMemberResource.java:142`; motivos: **[Suposición]** `OrganizationInvitationResource.java:113-119` |
| K3-06 | **La parte falla** (el SMTP rechaza o no está): **500** `{"errorMessage": "Failed to send invite email"}`. | 500: [API] `OrganizationMemberResource.java:145`; mensaje: **[Suposición]** `OrganizationInvitationResource.java:205-207` |
| K3-07 | Tras un fallo de envío **no queda una invitación pendiente**: 0 filas en `ORG_INVITATION` para ese email. Un reintento con el SMTP restaurado da 204 y entrega el correo (no 409 "pending invitation"). | **[Equipo]**. No está documentado. La fila se crea **antes** del envío (`OrganizationInvitationResource.java:186-191`) y el *rollback* tras la excepción es **[Suposición]**. Si queda huérfana, es un hallazgo. |
| K3-08 | **Tiempo**: Keycloak espera al SMTP como máximo lo configurado en `timeout`, `connectionTimeout` y `writeTimeout` del realm (10 000 ms por defecto). Con un SMTP que no responde y los tres en 2 000 ms, la API responde (500) en **≤ 2 s + 5 s de margen**. | **[Suposición]** `DefaultEmailSenderProvider.java:158-160` (la documentación de correo, `realms/email.adoc`, no menciona los *timeouts*). El margen de 5 s es **[Equipo]**. |
| K3-09 | **Límite cruzado K3+K1**: si el enlace generado no cabe en `INVITE_LINK` (2048), la invitación se rechaza **antes** de enviar el correo (0 correos y 0 filas). Nunca se envía un correo cuya invitación no quedó guardada. | **[Equipo]**. [DDL] `jpa-changelog-26.5.0.xml:208`; el enlace incluye un JWT con `redirectUri` (`OrganizationInvitationResource.java:237-241`) y `ORG.REDIRECT_URL` admite hasta 2048 (`jpa-changelog-26.0.0.xml:119`). **Hipótesis**. |

---

## 5. Contrato de K4 — Keycloak (broker) ↔ IdP OIDC

**Mensajes**: *front-channel*, redirección del navegador al `authorization_endpoint` del IdP y vuelta al *redirect URI* del broker; *back-channel*, `POST /token` y `GET /certs` (JWKS) desde Keycloak.
**Configuración que se fija en las pruebas**: IdP OIDC vinculado a la organización con un dominio (p. ej. `acme.test`); *auto-membership* activado; *review profile* = ON; *Trust Email* según el caso.

| ID | Cláusula | Fuente |
|---|---|---|
| K4-01 | **Conectividad**: Keycloak puede configurar el IdP a partir de sus metadatos (`/.well-known/openid-configuration`). Al pulsar el IdP en el login, el navegador se redirige al `authorization_endpoint` del IdP. | [Doc] `docs/documentation/server_admin/topics/identity-broker/oidc.adoc:99` |
| K4-02 | Login por broker con email del dominio de la organización, *auto-membership* activado y email **verificado** → usuario creado en el realm consumidor y **1** membresía del tipo configurado en el vínculo IdP–organización. | [Doc] `authenticating-members.adoc:108-116,128-133` |
| K4-03 | Si el dominio del email no coincide con ningún dominio de la organización, **la organización se omite**: el login puede terminar, pero **sin** membresía. | [Doc] `authenticating-members.adoc:115` |
| K4-04 | En la pantalla *review profile* (contexto `IDP_REVIEW`), un email de otro dominio se rechaza con "Email domain does not match any domain from the organization" y no se crea usuario ni membresía. | **[Suposición]** `OrganizationMemberValidator.java:66-68,103-118`. Que el email cambiado en la revisión deba verificarse: [Doc] `authenticating-members.adoc:121` |
| K4-05 | Email no verificado (`email_verified=false`, aunque *Trust Email* esté activo): no hay membresía por dominio hasta verificarlo, y el flujo pide la verificación (correo por K3). | [Doc] `authenticating-members.adoc:116-122` |
| K4-06 | Una **invitación** pendiente prevalece: el usuario invitado que entra por **cualquier** IdP con el mismo email queda como miembro `UNMANAGED`, sin importar dominio ni vínculo. | [Doc] `authenticating-members.adoc:85-89,144-147`; `managing-members.adoc:111-116` |
| K4-07 | **La parte cae** (IdP detenido después de la redirección o durante el *back-channel*): Keycloak muestra una página de error propia y deja **0** usuarios nuevos y **0** membresías nuevas. | **[Equipo]**. No está documentado. |
| K4-08 | **Tiempo del *back-channel***: las llamadas salientes de Keycloak al IdP usan `socket-timeout-millis` = 5000 y `connection-request-timeout-millis` = 5000 por defecto; `establish-connection-timeout-millis` no tiene valor por defecto. | [Doc] `docs/guides/server/outgoinghttp.adoc:36-43` |

---

## 6. Problemas detectados en los contratos (candidatos a Hallazgos, REQ-13 §8)

Salen de **leer** las fuentes, no de ejecutar. Se reportan como "problemas del contrato" (PDF §4.1 sección 8), no como defectos, hasta que un test los confirme.

| # | Problema | Fuentes en conflicto | Caso que lo confronta |
|---|---|---|---|
| PC-1 | `POST /organizations` responde 409 sin declararlo en su interfaz publicada | `OrganizationsResource.java:98-102` vs `:121-122` | A2 (REQ-04) |
| PC-2 | El tipo de contenido de `invite-user` difiere entre consumidor y proveedor | `agent.ts:218-219` vs `OrganizationMemberResource.java:133` | C5 (REQ-04) |
| PC-3 | La documentación cita rutas `/orgs/{orgId}/invitations` que el proveedor no expone | `managing-members.adoc:183-186` vs `RealmAdminResource.java:657` | C6 (REQ-04) |
| PC-4 | Ningún lado de K1 documenta qué pasa al exceder 255/4000/2048, y nadie valida longitud antes de la BD | DDL vs `OrganizationsValidation.java:33-48` | D4, D7, D8 |
| PC-5 | "Un dominio no puede compartirse" está documentado pero no lo impone el esquema | `managing-organization.adoc:50` vs `jpa-changelog-25.0.0.xml:121-133` | D10 |
| PC-6 | Ningún lado de K2 define un límite de tiempo | `admin-client.tsx:27-29`, `agent.ts:250-254` | C-T |
| PC-7 | Los *timeouts* SMTP solo están en el código | `DefaultEmailSenderProvider.java:158-160`; `realms/email.adoc` sin mención | M5 |

## 7. Verificación de los criterios de aceptación

| Criterio | Estado |
|---|---|
| Cada cláusula tiene fuente; las que salen solo del código están marcadas **[Suposición]** | ✅ 46 cláusulas (K1: 12, K2: 17, K3: 9, K4: 8), cada una con una marca y una ubicación |
| Toda cláusula "no documentada" tiene un esperado decidido por el equipo **antes** de ejecutar | ✅ Las **[Equipo]**: K1-05, K1-07, K1-09, K1-12, K2-13, K2-16, K3-07, K3-08 (margen), K3-09, K4-07. Si la observación las contradice → Hallazgos. |
| Cada cláusula tiene al menos un caso en REQ-04 | ✅ Matriz en [`diseno-casos-REQ-04.md`](diseno-casos-REQ-04.md) §4 |
