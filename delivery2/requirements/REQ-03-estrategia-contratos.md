# REQ-03 — Estrategia de integración y contratos de los conectores (PDF §3.2)

## Objetivo
Fijar la estrategia (pasos, driver o stub de cada paso) y escribir el **contrato de cada conector**: operaciones o mensajes, formatos, comportamiento de error y límites de tiempo, **con la fuente de cada cláusula**. Lo que solo sale del código va marcado **[Suposición]** (lab §4.1: "Contract of K1").

## Estrategia
**Bottom-up**, como el laboratorio:
| Paso | Sub-estructura | Integra | Driver | Sustitutos (fuera de la sub-estructura) |
|---|---|---|---|---|
| 1 | S1 | Keycloak + PostgreSQL (K1) | Cliente HTTP del test sobre la Admin REST | — |
| 2 | S3 | + Mailpit (K3) | Cliente HTTP (invitaciones) | Mailpit en lugar del SMTP corporativo; Toxiproxy para fallas de red |
| 3 | S4 | + IdP (K4) | Playwright (navegador) | 2.º Keycloak como IdP corporativo |
| 4 | S2 | Admin UI/`keycloak-admin-client` ↔ Keycloak (K2), por contrato | vitest (consumidor) / cliente HTTP (proveedor) | Stub del backend leído del contrato (solo lado consumidor) |
| 5 | Flujos B# | K2, K1, K3 (y K4) | Playwright + cliente HTTP | Mailpit, IdP |

Explicar por qué bottom-up (la BD es la dependencia de todos; los flujos solo tienen sentido cuando cada conector ya se verificó).

## Contratos — cláusulas mínimas a redactar y verificar
Fuentes admitidas, en orden de preferencia: (1) documentación oficial en `../../keycloak/docs/documentation/...`; (2) interfaz publicada de la API (anotaciones `@APIResponse`/OpenAPI de los recursos); (3) DDL de Liquibase; (4) comentarios; (5) código → **[Suposición]**.

### K1 — Keycloak → PostgreSQL
- Al crear una organización, existe 1 fila en `ORG` con `NAME`, `ALIAS` (= nombre si no se envía), `ENABLED`, `REALM_ID`, `GROUP_ID` no nulos y un grupo interno en `KEYCLOAK_GROUP` (fuente: changelogs 25.0.0/26.0.0; grupo interno: doc *managing-groups* o [Suposición]).
- Límites: `NAME`/`ALIAS`/dominio 255, `DESCRIPTION` 4000, `REDIRECT_URL` 2048 (DDL). **Qué responde la API al exceder un límite** no está documentado → decidirlo desde el contrato de la API (400) y marcarlo; el observado se reporta en hallazgos.
- Nombre/alias únicos por realm (DDL `UK_ORG_NAME`, `UK_ORG_ALIAS`; API 409 por `@APIResponse`/código).
- Membresía = fila en `USER_GROUP_MEMBERSHIP` con `GROUP_ID = ORG.GROUP_ID` y `MEMBERSHIP_TYPE` `UNMANAGED`/`MANAGED` (DDL 26.0.0 + doc *managing-members*).
- Invitación = fila en `ORG_INVITATION` (DDL 26.5.0); se elimina al aceptarse ([Suposición]: `InviteOrgActionTokenHandler`).
- Texto no ASCII ida y vuelta sin pérdida ([Suposición]/requisito del equipo).

### K2 — `keycloak-admin-client` → Admin REST (organizaciones)
- Rutas, métodos y parámetros que el cliente usa (`organizations.ts`): listar/contar/obtener/crear/actualizar/borrar organizaciones; miembros; `invite-user` (form-data `email`, `firstName`, `lastName`, query `client_id`); `invite-existing-user`; invitaciones.
- Códigos y cuerpos: 201 + `Location` al crear; 204 en invitar/borrar; 400 datos inválidos; 404 organización inexistente; 409 nombre duplicado / invitación pendiente / ya miembro (anotaciones + código).
- Forma de error: `{ "errorMessage": "..." }` ([Suposición] si no está en doc).
- **Tiempo**: el cliente no define timeout salvo que se configure (`client.ts`), y la Admin UI no lo configura (`admin-client.tsx`) → [Suposición] y riesgo.

### K3 — Keycloak → SMTP
- Invitar envía **exactamente un** correo al email normalizado (trim + minúsculas) con un enlace de registro (usuario nuevo) o action token (usuario existente) (doc *managing-members* §Inviting users; normalización: [Suposición]).
- Error: si el envío falla, respuesta 500 `Failed to send invite email` ([Suposición]); **estado de `ORG_INVITATION` tras el fallo**: no documentado → el equipo fija el esperado (no debe quedar invitación pendiente que bloquee un reintento) y se verifica.
- Tiempo: timeouts de conexión/lectura/escritura del realm, 10 s por defecto (`DefaultEmailSenderProvider:158-160`; buscar respaldo en `realms/email.adoc`).

### K4 — Keycloak (broker) ↔ IdP OIDC
- Front-channel: redirección al `authorization_endpoint` del IdP; back-channel: `token` y `certs`.
- Membresía por broker: pasos 1–4 de *authenticating-members.adoc* ("How organization membership is determined…"): invitación manda; resolución de org; dominio debe coincidir; email verificado requerido.
- Validación en revisión de perfil: error "Email domain does not match any domain from the organization" cuando el contexto es `IDP_REVIEW` y el IdP está vinculado con dominios ([Suposición]: `OrganizationMemberValidator`).
- Error: IdP inalcanzable → página de error de Keycloak, sin usuario ni membresía ([Suposición]).
- Tiempo: timeouts HTTP salientes de Keycloak hacia el IdP ([Suposición]; buscar config `http-client`).

## Criterios de aceptación
- [x] Cada cláusula tiene fuente; las de código están marcadas **[Suposición]**.
- [x] Toda cláusula marcada como "no documentada" tiene un **esperado decidido por el equipo** antes de ejecutar, y se registra si la observación lo contradice (alimenta Hallazgos).
- [x] Cada cláusula tiene al menos un caso que la verifica en REQ-04 (trazabilidad cláusula → caso).

## Entregable
`evidence/contratos-REQ-03.md` → sección 4 del documento.

## Bitácora

- **2026-12-01** — Hecho (papel, sin ejecución). Entregable: `../evidence/contratos-REQ-03.md`. Estrategia bottom-up con driver/stub por paso; 46 cláusulas (K1 12, K2 17, K3 9, K4 8), cada una con su fuente marcada [Doc]/[API]/[DDL]/[Cliente]/[Suposición]/[Equipo]; 10 cláusulas [Equipo] con el esperado fijado antes de ejecutar. 7 problemas de contrato PC-1…PC-7 (p. ej. `POST /organizations` responde 409 sin declararlo; `invite-user` declara `x-www-form-urlencoded` y el cliente envía `multipart`; la doc cita rutas `/orgs/…`), candidatos a REQ-13 §8. Detalle: `../bitacora/2026-12-01-req02-req03-req04.md`.
