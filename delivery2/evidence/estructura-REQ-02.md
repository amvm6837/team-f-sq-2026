# REQ-02 — Estructura: componentes, conectores y sub-estructuras (PDF Delivery 2 §3.1)

Equipo F · 2026-12-01 · Alimenta la **sección 3** del documento `team-F-p2` (REQ-13).

Sistema bajo prueba: Keycloak `999.0.0-SNAPSHOT` (= `main@d22c7c58`), imagen `team-f/keycloak:999.0.0-SNAPSHOT-d22c7c58` (`../results/version-bajo-prueba.md`).
Feature: **Organizations**.
Las rutas `archivo:línea` son relativas a `../../keycloak/` y se comprobaron en la copia local el 2026-12-01.
Este documento es de diseño: **nada aquí es un resultado**. Los riesgos son hipótesis hasta que un test de REQ-06…REQ-10 los muestre.

---

## 1. Diagrama de componentes y conectores

![Componentes y conectores](diagramas/componentes-conectores.png)

Fuente editable: [`diagramas/componentes-conectores.dot`](diagramas/componentes-conectores.dot) (Graphviz; también [`.svg`](diagramas/componentes-conectores.svg)).
Para regenerar: `dot -Tpng -Gdpi=150 componentes-conectores.dot -o componentes-conectores.png`.

Convenciones (igual que la figura 3.1 del laboratorio):
- **Límite del sistema** (recuadro azul): Admin UI/`keycloak-admin-client`, Keycloak y PostgreSQL. Son componentes **reales** en toda prueba.
- **Partes externas** (recuadro punteado): el servidor SMTP y el IdP corporativo no son del sistema. En las pruebas se **sustituyen** (§5).
- **Drivers e inyectores** (gris): el navegador (Playwright) y Toxiproxy. No son componentes del sistema y no cuentan como conectores.
- **K5** (punteado gris): conector entre réplicas de Keycloak. Queda como riesgo residual (§4).

## 2. Componentes

| Componente | Qué es | Real / sustituto en las pruebas | Fuente |
|---|---|---|---|
| **Admin UI / `keycloak-admin-client`** | Consola de administración (React) y su biblioteca cliente en TypeScript (`fetch`) | Real (código del repo, lado consumidor del contrato) | `js/apps/admin-ui/src/admin-client.tsx:27`, `js/libs/keycloak-admin-client/src/resources/organizations.ts:45` |
| **Keycloak** | Servidor (Quarkus): Admin REST, modelo de organizaciones, broker de identidad, envío de correo | Real: imagen construida desde la copia local (REQ-00) | `../results/imagen-keycloak.txt` |
| **PostgreSQL** | Almacén de datos de Keycloak; Liquibase crea el esquema | Real: `postgres:17.6-alpine` | `../results/versiones-herramientas.txt:35` |
| **Servidor SMTP corporativo** | Servidor de correo de la organización, al que Keycloak entrega las invitaciones | **Sustituto**: Mailpit `v1.33.1` | `../results/versiones-herramientas.txt:36` |
| **IdP OIDC corporativo** | Proveedor de identidad de la empresa cliente, contra el que Keycloak hace de broker | **Sustituto**: 2.º contenedor Keycloak (misma imagen, realm propio) | Decisión D-2/D-5 en `../CLAUDE.md` |

Drivers (no son componentes): navegador Chromium manejado por Playwright 1.65.1, Toxiproxy (inyección de fallas de red), cliente HTTP y conexión JDBC de los tests.

## 3. Tabla de conectores

Solo cuentan los conectores **entre componentes** (PDF §3.1).
Las llamadas internas de Keycloak (`OrganizationsResource` → `JpaOrganizationProvider` → `EmailTemplateProvider`) no son conectores: son módulos de un mismo componente.

| Conector | Une (desde → hacia) | Tipo | Interfaz | Fuente de la interfaz |
|---|---|---|---|---|
| **K1** | Keycloak → PostgreSQL | Conector de BD: JDBC/JPA (Hibernate) + Liquibase; síncrono | Tablas `ORG`, `ORG_DOMAIN`, `ORG_INVITATION`, `KEYCLOAK_GROUP`, `USER_GROUP_MEMBERSHIP` con sus restricciones (`UK_ORG_NAME`, `UK_ORG_ALIAS`, `UK_ORG_GROUP`, `UK_ORG_INVITATION_EMAIL`, `FK_ORG_INVITATION_ORG`) | `model/jpa/src/main/resources/META-INF/jpa-changelog-25.0.0.xml:99-134`, `jpa-changelog-26.0.0.xml:21-28,49-55,117-121`, `jpa-changelog-26.5.0.xml:183-234` |
| **K2** | Admin UI / `keycloak-admin-client` → Keycloak | Petición HTTP síncrona; JSON (y `multipart/form-data` en invitaciones) | `/admin/realms/{realm}/organizations[/{id}[/members[/invite-user\|/invite-existing-user]\|/invitations]]` | `services/src/main/java/org/keycloak/services/resources/admin/RealmAdminResource.java:657-659`; `organizations.ts:45-230` |
| **K3** | Keycloak → servidor SMTP | SMTP (Jakarta Mail), síncrono, parte externa | Mensaje de invitación (plantilla `org-invite`) con un enlace de registro o un *action token* | `services/.../organization/admin/resource/OrganizationInvitationResource.java:200-208`; `services/.../email/DefaultEmailSenderProvider.java:158-160` |
| **K4** | Keycloak (broker) ↔ IdP OIDC | OIDC. *Front-channel*: redirección del navegador al `authorization_endpoint`. *Back-channel*: HTTP a `/token` y `/certs` | Endpoints de descubrimiento, autorización, token y JWKS del IdP; *claims* `email` y `email_verified` | `docs/.../organizations/authenticating-members.adoc:79-133`; `docs/guides/server/outgoinghttp.adoc:36-43` |
| **K5** | Keycloak ↔ Keycloak | Infinispan/JGroups (caché distribuida) | Cachés del modelo de organizaciones | Residual (§4) |

## 4. Selección de sub-estructuras, justificada por riesgo

Mínimo del PDF: al menos cuatro sub-estructuras, una con un conector a un almacén de datos y una entre dos componentes que se comunican por red.
**Se cumple**:
- 4 sub-estructuras (S1–S4) más los flujos B#.
- S1 tiene el conector a almacén de datos (K1).
- S2, S3 y S4 cruzan la red (K2, K3 y K4 son HTTP o SMTP entre contenedores).

| Sub-est. | Componentes | Conector | Riesgo que mitiga | Evidencia (verificable en la copia local) |
|---|---|---|---|---|
| **S1** | Keycloak + PostgreSQL | K1 | **(a) El límite de longitud solo existe en un lado.** `ORG.NAME`, `ORG.ALIAS` y `ORG_DOMAIN.NAME` son `VARCHAR(255)`, pero ni el recurso REST ni el proveedor JPA validan longitud. Solo validan nombre en blanco, caracteres del alias y duplicados. Un nombre de 256 caracteres solo lo frena la BD (es el E1.2 del laboratorio, con una sola copia del límite en vez de dos). **(b) Carrera *check-then-act* en duplicados.** `create` consulta `getByName` y luego persiste; ante concurrencia, la única defensa es `UK_ORG_NAME`. **(c) Dominio único sin restricción en BD.** La documentación dice que un dominio no se comparte entre organizaciones, pero `ORG_DOMAIN` tiene clave primaria `(ID, NAME)` y ninguna restricción única sobre `NAME`; la unicidad solo la impone el código. | (a) `jpa-changelog-25.0.0.xml:113,125`, `jpa-changelog-26.0.0.xml:22`; `services/.../OrganizationsResource.java:111-123`; `model/jpa/.../JpaOrganizationProvider.java:104-127`; `server-spi-private/.../OrganizationsValidation.java:27,39-48`. (b) `JpaOrganizationProvider.java:121-123`, `jpa-changelog-25.0.0.xml:118`. (c) `jpa-changelog-25.0.0.xml:121-133`; `model/jpa/.../OrganizationAdapter.java:303-309`; `docs/.../managing-organization.adoc:50` |
| **S2** | Admin UI / `keycloak-admin-client` + Keycloak | K2, **por contrato** | **(a) Consumidor y proveedor evolucionan por separado.** Las rutas, los campos (`alias`, `domains[]`, `redirectUrl`) y la forma de error `{errorMessage}` están duplicados en TypeScript y en Java. **(b) El tipo de contenido de `invite-user` no coincide en papel.** El cliente envía `FormData` (`multipart/form-data`) y el recurso declara `@Consumes(APPLICATION_FORM_URLENCODED)`. **(c) Sin límite de tiempo en el consumidor.** El cliente solo aborta si se configura `timeout`, y la Admin UI no lo configura. Es el caso E4.1/B5 del laboratorio. **(d) Códigos no declarados.** `POST /organizations` responde 409 sin declararlo en `@APIResponses`. | (a) `organizations.ts:80-83`; `js/libs/keycloak-admin-client/src/defs/organizationRepresentation.ts:5-15`; `core/.../OrganizationRepresentation.java:30-40`; `js/libs/keycloak-admin-client/src/utils/fetchWithError.ts:1`. (b) `organizations.ts:156-169`; `js/libs/keycloak-admin-client/src/resources/agent.ts:218-219`; `js/apps/admin-ui/src/organizations/InviteMemberModal.tsx:34-38`; `services/.../OrganizationMemberResource.java:131-133`. (c) `agent.ts:250-254`; `js/libs/keycloak-admin-client/src/client.ts:35,86`; `js/apps/admin-ui/src/admin-client.tsx:27-29`. (d) `OrganizationsResource.java:98-102,121-122` |
| **S3** | Keycloak + PostgreSQL + SMTP | K3 (+K1) | **(a) Envío síncrono dentro de la petición REST.** Si el SMTP falla, la API responde 500; si no contesta, la petición espera hasta el *timeout* (10 s por defecto, configurable por realm). **(b) Orden "persistir y luego enviar".** La fila `ORG_INVITATION` se crea antes del envío y el *commit* ocurre al final de la petición. Si el envío falla, ¿queda una invitación huérfana que bloquea el reintento con 409 "pending invitation"? **(c) Datos que cruzan dos conectores.** El email se normaliza (`trim` + minúsculas) y debe coincidir en `ORG_INVITATION.EMAIL` y en el destinatario del correo; `INVITE_LINK` es `VARCHAR(2048)` y contiene un JWT con `redirectUri`. | (a) `OrganizationInvitationResource.java:200-208`; `DefaultEmailSenderProvider.java:158-160`. (b) `OrganizationInvitationResource.java:126-131,184-191`. (c) `OrganizationInvitationResource.java:117,195-198,237-241`; `jpa-changelog-26.5.0.xml:199,208` |
| **S4** | Keycloak + PostgreSQL + IdP externo | K4 (+K1, +K3 si se pide verificar el email) | **(a) Dos comportamientos según la configuración.** El validador rechaza un email de otro dominio **solo** en el contexto `IDP_REVIEW` y si la organización tiene dominios. En el resto de casos, la documentación dice que la organización "se omite" y el login termina bien **sin** membresía. **(b) La membresía por dominio exige email verificado**, aunque *Trust Email* esté activo. **(c) Back-channel hacia una parte externa** con *timeouts* HTTP salientes de 5 s por defecto. | (a) `services/.../organization/validator/OrganizationMemberValidator.java:66-68,103-118`; `docs/.../authenticating-members.adoc:108-116`. (b) `authenticating-members.adoc:116-122`. (c) `docs/guides/server/outgoinghttp.adoc:36-43` |
| **Flujos B#** | Admin UI/cliente + Keycloak + PostgreSQL + SMTP (+IdP) | K2, K1, K3 (K4) | La invitación **solo** está completa cuando cruza los tres conectores: invitar (K2) → correo (K3) → aceptar en el navegador → membresía y borrado de la invitación (K1). Cada conector puede pasar sus pruebas por separado y el flujo fallar en las costuras. | `OrganizationInvitationResource.java:184-215`; `services/.../authentication/actiontoken/inviteorg/InviteOrgActionTokenHandler.java:148-175`; `docs/.../managing-members.adoc:100-116,177` |

Orden: **S1 → S3 → S4 → S2 → B#**, *bottom-up* (justificación y drivers en REQ-03).

## 5. Sustitutos y la suposición que hace cada uno

| Sustituto | Reemplaza a | Suposición sobre el sistema real | Qué **no** puede mostrar |
|---|---|---|---|
| **Mailpit** `v1.33.1` | Servidor SMTP corporativo | Acepta SMTP sin TLS ni autenticación y entrega lo que recibe tal cual. Su API REST refleja exactamente lo que llegó por K3. | TLS/STARTTLS, autenticación SMTP, rechazos por políticas (SPF/DKIM, tamaño), colas y reintentos de un MTA real |
| **2.º Keycloak** (misma imagen, otro realm) | IdP OIDC corporativo | Un IdP OIDC estándar emite `email` y `email_verified` como Keycloak, con descubrimiento en `/.well-known/openid-configuration`. | Particularidades de IdP comerciales (Entra ID, Okta): *claims* con otros nombres, firmas y rotación de claves distintas |
| **Toxiproxy** | Red degradada entre Keycloak y PostgreSQL o SMTP | Las fallas de red reales se parecen a `latency`, `timeout` y `reset_peer` de Toxiproxy. | Particiones asimétricas, pérdida parcial de paquetes, DNS |
| **Playwright/Chromium** | Usuario con un navegador | Un navegador moderno sigue redirecciones y envía formularios como un usuario. | Otros navegadores, accesibilidad, extensiones |

Ninguno de estos sustituye un componente **dentro** de una sub-estructura: en S1–S4, Keycloak y PostgreSQL son siempre los contenedores reales, y no hay mocks de Keycloak, de PostgreSQL ni del conector bajo prueba (regla 3 de `../CLAUDE.md`).

## 6. Riesgo residual (sub-estructuras no elegidas)

| Sub-estructura no elegida | Por qué no se elige | Qué podría fallar sin detectarse |
|---|---|---|
| **S5: Keycloak ↔ Keycloak (K5, Infinispan/JGroups)** | Exige un clúster de 2+ nodos con descubrimiento JGroups dentro de Testcontainers. Es caro en tiempo y memoria y fácil de volver inestable (*flaky*). Keycloak ya lo cubre en `test-framework/clustering`. | Caché de organizaciones obsoleta en otra réplica (p. ej. una organización deshabilitada que sigue aceptando miembros en el nodo B) |
| **Federación LDAP de miembros** (Keycloak ↔ LDAP) | Organizations no la exige y añade otro componente externo (OpenLDAP). Fuera del alcance de la feature en D1. | Miembros federados sin membresía, o con el tipo de membresía equivocado |
| **SAML como IdP de la organización** | K4 ya ejerce el broker con OIDC. SAML duplicaría el esfuerzo con otro protocolo. | Errores de *mapping* de atributos SAML a `email` |
| **Eventos de administración** (Keycloak → *event listeners*/almacén de eventos) | No cambian el estado de la organización; son observabilidad. | Eventos `ORGANIZATION`/`ACTION` ausentes o con la representación incorrecta (`OrganizationInvitationResource.java:210-213`) |
| **Account Console** (cliente JS ↔ Account REST) | Organizations solo expone allí una vista de lectura; el contrato que importa está en la Admin REST (K2). | El usuario no ve sus organizaciones en la consola de cuenta |
| **Keycloak ↔ PostgreSQL en migración** (Liquibase desde una versión anterior) | Las pruebas arrancan siempre con una BD vacía. | Una migración que deje `ORG.ALIAS` mal calculado en BD con datos previos (`jpa-changelog-26.0.0.xml:24-26`) |

## 7. Verificación de los criterios de aceptación

| Criterio | Cómo se comprobó | Estado |
|---|---|---|
| El diagrama y la tabla coinciden 1:1 | Diagrama: aristas K1, K2, K3, K4, K5 entre Admin UI/cliente, Keycloak, PostgreSQL, SMTP, IdP y réplica. Tabla §3: las mismas 5 filas, con los mismos extremos y nombres. Navegador y Toxiproxy aparecen en ambos como drivers, no como conectores. | ✅ |
| Cada riesgo tiene `archivo:línea` o sección de documentación verificable | Todas las referencias de §3–§6 se abrieron en `../../keycloak` el 2026-12-01 (ver bitácora). | ✅ |
| ≥4 sub-estructuras, una con almacén de datos, una por red | S1–S4; S1 sobre PostgreSQL; S2–S4 por red | ✅ |
