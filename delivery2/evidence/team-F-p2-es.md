# Entrega 2: Verificación a nivel de integración

**Software Quality 2026-II · Equipo F · Sistema bajo prueba: Keycloak (feature *Organizations*)**

Todas las cifras y todos los veredictos de este documento salen de ejecuciones reales guardadas en `delivery2/results/`. Cada sección indica el archivo de origen.
La **corrida de referencia** es `results/20261201-193625/`: las seis suites con un solo comando (`pwsh ./run-tests.ps1`), con resumen en `results/runner-final-REQ12.txt`.
Las tablas de contratos, casos, cobertura y veredictos se copian de las evidencias con `python -I scripts/documento.py`. El mismo script cruza los IDs del documento con los del runner (`results/req-13/trazabilidad.txt`).

---

## 0. Objetivo y alcance

**Objetivo.**
Verificar, **a nivel de integración**, si los componentes reales que rodean a la feature *Organizations* de Keycloak interactúan como se especifica.
Para eso: se identifican los componentes y conectores, se eligen cuatro sub-estructuras por riesgo y un orden de integración, se enuncia el contrato de cada conector, y se diseñan, implementan y evalúan pruebas cuyo **objeto es la interacción**.

**Qué es una prueba de integración aquí.**
El objeto de prueba es una **sub-estructura**: al menos dos componentes reales y el conector entre ellos.
Dentro de la sub-estructura todo es real: Keycloak (imagen construida desde la versión bajo prueba) y PostgreSQL.
Solo se sustituye lo que queda **fuera** de ella: el servidor SMTP y el IdP corporativos, que son partes externas.
El oráculo observa la interacción **en el conector o al otro lado**: la BD por una conexión JDBC propia, el buzón por la API de Mailpit, el IdP por su *access log* y la interfaz entre cliente y servidor por un contrato compartido. No basta la respuesta del llamador.

**Qué queda dentro:**
- K1 Keycloak ↔ PostgreSQL, K2 `keycloak-admin-client`/Admin UI ↔ Admin REST, K3 Keycloak ↔ SMTP, K4 Keycloak ↔ IdP OIDC.
- Altas, límites y unicidad de organizaciones; membresías; invitaciones por correo; login por *broker* con dominios de organización.
- Fallas inyectadas en las partes y en los conectores: una parte que falla, una que no responde y una conexión cortada.
- Dos flujos de negocio (principal y de error) y tres flujos más con fallas, todos sobre tres o más componentes.

**Qué queda fuera, y por qué:**
- **Pruebas de un solo componente**: fueron la entrega 1 (`delivery1/`).
- **Pruebas E2E solo por la interfaz externa**: aquí los flujos miran cada conector, no solo la pantalla final (§8.5).
- **Atributos de calidad** como rendimiento, carga o seguridad: el enunciado los excluye (PDF §2). D12 usa concurrencia solo para provocar una carrera, no para medir rendimiento.
- **K5**, Keycloak ↔ Keycloak (Infinispan), y otras sub-estructuras no elegidas: son riesgo residual (§3.5).

---

## 1. Equipo

**Equipo F.**
Integrantes: **[COMPLETAR: nombres completos de los integrantes]**

---

## 2. Sistema de software

**Keycloak** es un servidor de gestión de identidad y acceso de código abierto. Ofrece inicio de sesión único, OIDC/SAML, federación de usuarios, intermediación de identidad (*identity brokering*) y consola de administración.
La feature **Organizations** modela organizaciones dentro de un realm: miembros (`MANAGED`/`UNMANAGED`), dominios de correo, proveedores de identidad vinculados e invitaciones por correo.
Es la misma feature de la entrega 1. Ahora se miran sus interacciones con la BD, el correo, el IdP externo y el cliente JS.

**Versión bajo prueba** (fuente: `results/version-bajo-prueba.md`, `results/imagen-keycloak.txt`):

| Dato | Valor |
|---|---|
| Repositorio | https://github.com/keycloak/keycloak, rama `main` |
| Commit | [`d22c7c587818ecf3517c349e9efa199b24623bbe`](https://github.com/keycloak/keycloak/tree/d22c7c587818ecf3517c349e9efa199b24623bbe), versión `999.0.0-SNAPSHOT`. Es la misma copia que la entrega 1, identificada por huella `bb37ff47…`. |
| Imagen bajo prueba | `team-f/keycloak:999.0.0-SNAPSHOT-d22c7c58`, id `sha256:737499e3…`. Se construyó **desde la copia local**: la distribución con `mvn -pl quarkus/deployment,quarkus/dist -am install` y el `Dockerfile` oficial de `quarkus/container`, con las bases UBI fijadas por digest. |
| Integridad de la copia | 13 508 archivos verificados contra su hash de blob git (0 distintos) tras normalizar los fines de línea CRLF→LF. Se restauraron 7 scripts `bin/` desde upstream en el mismo commit. |
| Arranque | `ORGANIZATION enabled=true`; `GET /admin/realms/req00/organizations → 200 []`; listo en unos 21,5 s |
| Plan B (AWS) | **No se activó**: el build local tardó 2 min 37 s y la imagen arranca localmente |

**Repositorio del equipo:** https://github.com/amvm6837/team-f-sq-2026, rama `feat-entrega_2`, carpeta `delivery2/`.
El código de las suites y las evidencias de las corridas están en el commit `e513f9b52d9e39ab8bf6a532bbedcb578adfc843`. Este documento y su PDF se suben en la misma rama.

---

## 3. Estructura y sub-estructuras

Fuente: `evidence/estructura-REQ-02.md`. Las rutas `archivo:línea` son relativas a la copia de Keycloak.

### 3.1 Diagrama de componentes y conectores

![Componentes y conectores](diagramas/componentes-conectores.png)

- **Límite del sistema** (recuadro azul): Admin UI/`keycloak-admin-client`, Keycloak y PostgreSQL. Son reales en toda prueba.
- **Partes externas** (recuadro punteado): el servidor SMTP y el IdP corporativos. En las pruebas se sustituyen (§3.4).
- **Drivers e inyectores** (gris): el navegador (Playwright) y Toxiproxy. No son componentes ni cuentan como conectores.
- **K5** (gris punteado): conector entre réplicas de Keycloak; queda como riesgo residual.

### 3.2 Componentes y conectores

<!-- INICIO:COMPONENTES -->
| Componente | Qué es | Real / sustituto en las pruebas | Fuente |
|---|---|---|---|
| **Admin UI / `keycloak-admin-client`** | Consola de administración (React) y su biblioteca cliente en TypeScript (`fetch`) | Real (código del repo, lado consumidor del contrato) | `js/apps/admin-ui/src/admin-client.tsx:27`, `js/libs/keycloak-admin-client/src/resources/organizations.ts:45` |
| **Keycloak** | Servidor (Quarkus): Admin REST, modelo de organizaciones, broker de identidad, envío de correo | Real: imagen construida desde la copia local (REQ-00) | `../results/imagen-keycloak.txt` |
| **PostgreSQL** | Almacén de datos de Keycloak; Liquibase crea el esquema | Real: `postgres:17.6-alpine` | `../results/versiones-herramientas.txt:35` |
| **Servidor SMTP corporativo** | Servidor de correo de la organización, al que Keycloak entrega las invitaciones | **Sustituto**: Mailpit `v1.33.1` | `../results/versiones-herramientas.txt:36` |
| **IdP OIDC corporativo** | Proveedor de identidad de la empresa cliente, contra el que Keycloak hace de broker | **Sustituto**: 2.º contenedor Keycloak (misma imagen, realm propio) | Decisión D-2/D-5 en `../CLAUDE.md` |
<!-- FIN:COMPONENTES -->

Solo cuentan los conectores **entre componentes**. Las llamadas internas de Keycloak (`OrganizationsResource` → `JpaOrganizationProvider` → `EmailTemplateProvider`) son módulos de un mismo componente.

<!-- INICIO:CONECTORES -->
| Conector | Une (desde → hacia) | Tipo | Interfaz | Fuente de la interfaz |
|---|---|---|---|---|
| **K1** | Keycloak → PostgreSQL | Conector de BD: JDBC/JPA (Hibernate) + Liquibase; síncrono | Tablas `ORG`, `ORG_DOMAIN`, `ORG_INVITATION`, `KEYCLOAK_GROUP`, `USER_GROUP_MEMBERSHIP` con sus restricciones (`UK_ORG_NAME`, `UK_ORG_ALIAS`, `UK_ORG_GROUP`, `UK_ORG_INVITATION_EMAIL`, `FK_ORG_INVITATION_ORG`) | `model/jpa/src/main/resources/META-INF/jpa-changelog-25.0.0.xml:99-134`, `jpa-changelog-26.0.0.xml:21-28,49-55,117-121`, `jpa-changelog-26.5.0.xml:183-234` |
| **K2** | Admin UI / `keycloak-admin-client` → Keycloak | Petición HTTP síncrona; JSON (y `multipart/form-data` en invitaciones) | `/admin/realms/{realm}/organizations[/{id}[/members[/invite-user\|/invite-existing-user]\|/invitations]]` | `services/src/main/java/org/keycloak/services/resources/admin/RealmAdminResource.java:657-659`; `organizations.ts:45-230` |
| **K3** | Keycloak → servidor SMTP | SMTP (Jakarta Mail), síncrono, parte externa | Mensaje de invitación (plantilla `org-invite`) con un enlace de registro o un *action token* | `services/.../organization/admin/resource/OrganizationInvitationResource.java:200-208`; `services/.../email/DefaultEmailSenderProvider.java:158-160` |
| **K4** | Keycloak (broker) ↔ IdP OIDC | OIDC. *Front-channel*: redirección del navegador al `authorization_endpoint`. *Back-channel*: HTTP a `/token` y `/certs` | Endpoints de descubrimiento, autorización, token y JWKS del IdP; *claims* `email` y `email_verified` | `docs/.../organizations/authenticating-members.adoc:79-133`; `docs/guides/server/outgoinghttp.adoc:36-43` |
| **K5** | Keycloak ↔ Keycloak | Infinispan/JGroups (caché distribuida) | Cachés del modelo de organizaciones | Residual (§4) |
<!-- FIN:CONECTORES -->

### 3.3 Selección de sub-estructuras, justificada por riesgo

El enunciado pide al menos cuatro sub-estructuras, una con un almacén de datos y otra entre dos componentes que se comunican por red.
**Se cumple**: S1–S4 más los flujos B#. S1 tiene el conector a almacén de datos (K1). S2, S3 y S4 cruzan la red entre contenedores (K2, K3, K4).
Los riesgos de esta tabla eran **hipótesis** de diseño. Las que un test confirmó están en §8.

<!-- INICIO:SELECCION -->
| Sub-est. | Componentes | Conector | Riesgo que mitiga | Evidencia (verificable en la copia local) |
|---|---|---|---|---|
| **S1** | Keycloak + PostgreSQL | K1 | **(a) El límite de longitud solo existe en un lado.** `ORG.NAME`, `ORG.ALIAS` y `ORG_DOMAIN.NAME` son `VARCHAR(255)`, pero ni el recurso REST ni el proveedor JPA validan longitud. Solo validan nombre en blanco, caracteres del alias y duplicados. Un nombre de 256 caracteres solo lo frena la BD (es el E1.2 del laboratorio, con una sola copia del límite en vez de dos). **(b) Carrera *check-then-act* en duplicados.** `create` consulta `getByName` y luego persiste; ante concurrencia, la única defensa es `UK_ORG_NAME`. **(c) Dominio único sin restricción en BD.** La documentación dice que un dominio no se comparte entre organizaciones, pero `ORG_DOMAIN` tiene clave primaria `(ID, NAME)` y ninguna restricción única sobre `NAME`; la unicidad solo la impone el código. | (a) `jpa-changelog-25.0.0.xml:113,125`, `jpa-changelog-26.0.0.xml:22`; `services/.../OrganizationsResource.java:111-123`; `model/jpa/.../JpaOrganizationProvider.java:104-127`; `server-spi-private/.../OrganizationsValidation.java:27,39-48`. (b) `JpaOrganizationProvider.java:121-123`, `jpa-changelog-25.0.0.xml:118`. (c) `jpa-changelog-25.0.0.xml:121-133`; `model/jpa/.../OrganizationAdapter.java:303-309`; `docs/.../managing-organization.adoc:50` |
| **S2** | Admin UI / `keycloak-admin-client` + Keycloak | K2, **por contrato** | **(a) Consumidor y proveedor evolucionan por separado.** Las rutas, los campos (`alias`, `domains[]`, `redirectUrl`) y la forma de error `{errorMessage}` están duplicados en TypeScript y en Java. **(b) El tipo de contenido de `invite-user` no coincide en papel.** El cliente envía `FormData` (`multipart/form-data`) y el recurso declara `@Consumes(APPLICATION_FORM_URLENCODED)`. **(c) Sin límite de tiempo en el consumidor.** El cliente solo aborta si se configura `timeout`, y la Admin UI no lo configura. Es el caso E4.1/B5 del laboratorio. **(d) Códigos no declarados.** `POST /organizations` responde 409 sin declararlo en `@APIResponses`. | (a) `organizations.ts:80-83`; `js/libs/keycloak-admin-client/src/defs/organizationRepresentation.ts:5-15`; `core/.../OrganizationRepresentation.java:30-40`; `js/libs/keycloak-admin-client/src/utils/fetchWithError.ts:1`. (b) `organizations.ts:156-169`; `js/libs/keycloak-admin-client/src/resources/agent.ts:218-219`; `js/apps/admin-ui/src/organizations/InviteMemberModal.tsx:34-38`; `services/.../OrganizationMemberResource.java:131-133`. (c) `agent.ts:250-254`; `js/libs/keycloak-admin-client/src/client.ts:35,86`; `js/apps/admin-ui/src/admin-client.tsx:27-29`. (d) `OrganizationsResource.java:98-102,121-122` |
| **S3** | Keycloak + PostgreSQL + SMTP | K3 (+K1) | **(a) Envío síncrono dentro de la petición REST.** Si el SMTP falla, la API responde 500; si no contesta, la petición espera hasta el *timeout* (10 s por defecto, configurable por realm). **(b) Orden "persistir y luego enviar".** La fila `ORG_INVITATION` se crea antes del envío y el *commit* ocurre al final de la petición. Si el envío falla, ¿queda una invitación huérfana que bloquea el reintento con 409 "pending invitation"? **(c) Datos que cruzan dos conectores.** El email se normaliza (`trim` + minúsculas) y debe coincidir en `ORG_INVITATION.EMAIL` y en el destinatario del correo; `INVITE_LINK` es `VARCHAR(2048)` y contiene un JWT con `redirectUri`. | (a) `OrganizationInvitationResource.java:200-208`; `DefaultEmailSenderProvider.java:158-160`. (b) `OrganizationInvitationResource.java:126-131,184-191`. (c) `OrganizationInvitationResource.java:117,195-198,237-241`; `jpa-changelog-26.5.0.xml:199,208` |
| **S4** | Keycloak + PostgreSQL + IdP externo | K4 (+K1, +K3 si se pide verificar el email) | **(a) Dos comportamientos según la configuración.** El validador rechaza un email de otro dominio **solo** en el contexto `IDP_REVIEW` y si la organización tiene dominios. En el resto de casos, la documentación dice que la organización "se omite" y el login termina bien **sin** membresía. **(b) La membresía por dominio exige email verificado**, aunque *Trust Email* esté activo. **(c) Back-channel hacia una parte externa** con *timeouts* HTTP salientes de 5 s por defecto. | (a) `services/.../organization/validator/OrganizationMemberValidator.java:66-68,103-118`; `docs/.../authenticating-members.adoc:108-116`. (b) `authenticating-members.adoc:116-122`. (c) `docs/guides/server/outgoinghttp.adoc:36-43` |
| **Flujos B#** | Admin UI/cliente + Keycloak + PostgreSQL + SMTP (+IdP) | K2, K1, K3 (K4) | La invitación **solo** está completa cuando cruza los tres conectores: invitar (K2) → correo (K3) → aceptar en el navegador → membresía y borrado de la invitación (K1). Cada conector puede pasar sus pruebas por separado y el flujo fallar en las costuras. | `OrganizationInvitationResource.java:184-215`; `services/.../authentication/actiontoken/inviteorg/InviteOrgActionTokenHandler.java:148-175`; `docs/.../managing-members.adoc:100-116,177` |
<!-- FIN:SELECCION -->

### 3.4 Sustitutos y la suposición que hace cada uno

<!-- INICIO:SUSTITUTOS -->
| Sustituto | Reemplaza a | Suposición sobre el sistema real | Qué **no** puede mostrar |
|---|---|---|---|
| **Mailpit** `v1.33.1` | Servidor SMTP corporativo | Acepta SMTP sin TLS ni autenticación y entrega lo que recibe tal cual. Su API REST refleja exactamente lo que llegó por K3. | TLS/STARTTLS, autenticación SMTP, rechazos por políticas (SPF/DKIM, tamaño), colas y reintentos de un MTA real |
| **2.º Keycloak** (misma imagen, otro realm) | IdP OIDC corporativo | Un IdP OIDC estándar emite `email` y `email_verified` como Keycloak, con descubrimiento en `/.well-known/openid-configuration`. | Particularidades de IdP comerciales (Entra ID, Okta): *claims* con otros nombres, firmas y rotación de claves distintas |
| **Toxiproxy** | Red degradada entre Keycloak y PostgreSQL o SMTP | Las fallas de red reales se parecen a `latency`, `timeout` y `reset_peer` de Toxiproxy. | Particiones asimétricas, pérdida parcial de paquetes, DNS |
| **Playwright/Chromium** | Usuario con un navegador | Un navegador moderno sigue redirecciones y envía formularios como un usuario. | Otros navegadores, accesibilidad, extensiones |
<!-- FIN:SUSTITUTOS -->

Ninguno sustituye un componente **dentro** de una sub-estructura: en S1–S4, Keycloak y PostgreSQL son siempre los contenedores reales, sin mocks de Keycloak, de PostgreSQL ni del conector bajo prueba.
La única excepción admitida es el lado consumidor del contrato de K2, que corre contra un *stub* **generado desde el archivo de contrato** (§4.1).

### 3.5 Riesgo residual (sub-estructuras no elegidas)

<!-- INICIO:RESIDUAL -->
| Sub-estructura no elegida | Por qué no se elige | Qué podría fallar sin detectarse |
|---|---|---|
| **S5: Keycloak ↔ Keycloak (K5, Infinispan/JGroups)** | Exige un clúster de 2+ nodos con descubrimiento JGroups dentro de Testcontainers. Es caro en tiempo y memoria y fácil de volver inestable (*flaky*). Keycloak ya lo cubre en `test-framework/clustering`. | Caché de organizaciones obsoleta en otra réplica (p. ej. una organización deshabilitada que sigue aceptando miembros en el nodo B) |
| **Federación LDAP de miembros** (Keycloak ↔ LDAP) | Organizations no la exige y añade otro componente externo (OpenLDAP). Fuera del alcance de la feature en D1. | Miembros federados sin membresía, o con el tipo de membresía equivocado |
| **SAML como IdP de la organización** | K4 ya ejerce el broker con OIDC. SAML duplicaría el esfuerzo con otro protocolo. | Errores de *mapping* de atributos SAML a `email` |
| **Eventos de administración** (Keycloak → *event listeners*/almacén de eventos) | No cambian el estado de la organización; son observabilidad. | Eventos `ORGANIZATION`/`ACTION` ausentes o con la representación incorrecta (`OrganizationInvitationResource.java:210-213`) |
| **Account Console** (cliente JS ↔ Account REST) | Organizations solo expone allí una vista de lectura; el contrato que importa está en la Admin REST (K2). | El usuario no ve sus organizaciones en la consola de cuenta |
| **Keycloak ↔ PostgreSQL en migración** (Liquibase desde una versión anterior) | Las pruebas arrancan siempre con una BD vacía. | Una migración que deje `ORG.ALIAS` mal calculado en BD con datos previos (`jpa-changelog-26.0.0.xml:24-26`) |
<!-- FIN:RESIDUAL -->

---

## 4. Estrategia y contratos

Fuente: `evidence/contratos-REQ-03.md`.

### 4.1 Estrategia de integración: *bottom-up*

<!-- INICIO:ESTRATEGIA -->
| Paso | Sub-estructura | Integra | Driver (llamador aún no integrado) | Sustitutos (fuera de la sub-estructura) | Oráculo |
|---|---|---|---|---|---|
| 1 | **S1** | Keycloak + PostgreSQL (K1) | Cliente HTTP del test (Java) sobre la Admin REST | — | Conexión JDBC propia del test, independiente de Keycloak |
| 2 | **S3** | + Mailpit (K3) | Cliente HTTP (invitaciones) | Mailpit en lugar del SMTP corporativo; Toxiproxy delante de Mailpit para fallas de red | API REST de Mailpit + JDBC |
| 3 | **S4** | + IdP (K4) | Playwright (navegador) | 2.º Keycloak como IdP corporativo | Estado en ambos realms/servidores (Admin REST del IdP + JDBC del consumidor) |
| 4 | **S2** | Admin UI/`keycloak-admin-client` ↔ Keycloak (K2), por contrato | Consumidor: vitest con el cliente real. Proveedor: cliente HTTP que reproduce las interacciones | Consumidor: *stub* del backend generado **desde el archivo de contrato** (`../contracts/organizations-api.json`). Proveedor: ninguno (Keycloak real) | Archivo de contrato compartido (comparación por tipo + reglas) |
| 5 | **Flujos B#** | K2, K1, K3 (y K4) | Playwright + `keycloak-admin-client` | Mailpit, IdP | JDBC + Mailpit + lo que ve el usuario |
<!-- FIN:ESTRATEGIA -->

**Por qué *bottom-up*** (como el laboratorio):
1. PostgreSQL es la dependencia de todos. Si K1 no está verificado, un fallo en S3 podría venir de K1 y no de K3.
2. Cada paso añade **un** conector nuevo sobre una base ya verificada. Si el paso *n* falla, el defecto está en el conector *n* o en su interacción con los anteriores.
3. Los flujos B# se ejecutan cuando cada conector ya pasó sus pruebas por separado. Así, un fallo en B# señala una **costura** entre conectores (H-9 es un ejemplo).
4. *Top-down* exigiría *stubs* de Keycloak para probar primero la Admin UI. Eso contradice la regla "dentro de la sub-estructura todo es real". En S2, el *stub* aparece solo del lado consumidor del contrato.

### 4.2 Cómo leer las fuentes de cada cláusula

<!-- INICIO:FUENTES -->
| Marca | Fuente | Peso |
|---|---|---|
| **[Doc]** | Documentación oficial: `docs/documentation/server_admin/...` o `docs/guides/...` | Contrato publicado |
| **[API]** | Interfaz publicada de la Admin REST: anotaciones `@APIResponse`/`@Consumes`/`@Path`, que generan el OpenAPI | Contrato publicado |
| **[DDL]** | Changelogs de Liquibase (`model/jpa/src/main/resources/META-INF/jpa-changelog-*.xml`) | Contrato del esquema |
| **[Cliente]** | Código del consumidor (`keycloak-admin-client`, Admin UI). En un contrato *consumer-driven* define lo que el consumidor necesita. | Lado consumidor |
| **[Suposición]** | **Solo** el código de producción del proveedor; no hay documento que lo respalde | **Suposición** (PDF §3.2) |
| **[Equipo]** | Nada lo documenta: el **equipo decide el esperado antes de ejecutar**. Si la observación lo contradice, es un hallazgo (REQ-13 §8) y el test conserva el esperado (regla 7 de "hecho"). | Decisión previa |
<!-- FIN:FUENTES -->

Hay 46 cláusulas: K1 12, K2 17, K3 9 y K4 8. Las **[Equipo]** se fijaron **antes** de ejecutar: K1-05, K1-07, K1-09, K1-12, K2-13, K2-16, K3-07, el margen de K3-08, K3-09 y K4-07.

### 4.3 Contrato de K1: Keycloak → PostgreSQL

**Operaciones**: Liquibase crea o migra el esquema al arrancar; JPA inserta, lee y borra en las tablas de organizaciones.
**Formato**: filas en las tablas de la interfaz (§3.2). **Errores**: K1-03, K1-05, K1-06, K1-07, K1-08, K1-12. **Tiempo**: no hay ninguno documentado; K1-12 fija el del equipo.

<!-- INICIO:K1 -->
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
<!-- FIN:K1 -->

### 4.4 Contrato de K2: `keycloak-admin-client` / Admin UI → Admin REST

Lado consumidor: `js/libs/keycloak-admin-client/src/resources/organizations.ts`, usado por `js/apps/admin-ui`. Lado proveedor: `services/.../organization/admin/resource/*.java`.
Base: `/admin/realms/{realm}/organizations`. El contrato es ***consumer-driven***: solo entran las interacciones que el cliente real usa.
El archivo compartido es `contracts/organizations-api.json`. **Tiempo**: solo K2-16 ([Equipo]).

<!-- INICIO:K2-OPS -->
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
<!-- FIN:K2-OPS -->

Cláusulas transversales:

<!-- INICIO:K2-TRANS -->
| ID | Cláusula | Fuente |
|---|---|---|
| K2-13 | **Tipo de contenido de `invite-user`/`invite-existing-user`**: el proveedor acepta lo que envía el consumidor real (`multipart/form-data`) y responde 204. | **[Equipo]** (contrato *consumer-driven*). **Problema de contrato en papel**: el proveedor declara `@Consumes(MediaType.APPLICATION_FORM_URLENCODED)` (`OrganizationMemberResource.java:133,156`) y el consumidor envía `FormData` sin fijar `content-type` (`agent.ts:218-219,229-234`). Si el proveedor responde 415, es un hallazgo. |
| K2-14 | **Forma de error**: toda respuesta 4xx/5xx de estas rutas lleva un cuerpo JSON con `errorMessage` (string); el consumidor lo usa como mensaje del `NetworkError`. | **[Suposición]** proveedor: `services/.../ErrorResponse.java:46-50`, `core/.../ErrorRepresentation.java:27`. [Cliente] `utils/fetchWithError.ts:1,18-28`. No está en la documentación. |
| K2-15 | **Nombres de campo y tipos**: `alias` (string), `domains` (*array* de objetos `{name, verified}`), `enabled` (boolean). Un cambio de nombre o de formato en un solo lado rompe el contrato. | [Cliente] `defs/organizationRepresentation.ts:5-15`, `defs/organizationDomainRepresentation.ts`; [API] esquema `OrganizationRepresentation` |
| K2-16 | **Tiempo**: si el proveedor no responde, el consumidor reporta un error en **≤ 10 s** y no se queda esperando para siempre. | **[Equipo]**. Nada lo documenta en ninguno de los dos lados. El cliente solo aborta si se configura `timeout` (`agent.ts:250-254`, `client.ts:35,86,130`) y la Admin UI lo crea **sin** `timeout` (`admin-client.tsx:27-29`). **Hipótesis**: hoy no se cumple (E4.1/B5 del laboratorio). |
| K2-17 | **Ruta de las invitaciones**: la ruta publicada es `/admin/realms/{realm}/organizations/{orgId}/invitations`. | [API] `RealmAdminResource.java:657`, `OrganizationResource.java:143`. **Problema de contrato**: la documentación dice `/admin/realms/{realm}/orgs/{orgId}/invitations` (`managing-members.adoc:183-186`), una ruta que no existe en el proveedor. |
<!-- FIN:K2-TRANS -->

### 4.5 Contrato de K3: Keycloak → servidor SMTP

**Mensaje**: correo de invitación (plantilla `org-invite`) enviado de forma **síncrona** durante `POST …/members/invite-user` o `…/invite-existing-user`.
**Configuración**: `smtpServer` del realm (`host`, `port`, `from`, `timeout`, `connectionTimeout`, `writeTimeout`).

<!-- INICIO:K3 -->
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
<!-- FIN:K3 -->

### 4.6 Contrato de K4: Keycloak (broker) ↔ IdP OIDC

**Mensajes**: por el *front-channel*, la redirección del navegador al `authorization_endpoint` del IdP y la vuelta al broker. Por el *back-channel*, `POST /token` y `GET /certs` desde Keycloak.
**Configuración fijada en las pruebas**: IdP OIDC vinculado a la organización con el dominio `acme.test`, *auto-membership* activado, *review profile* y *Trust Email* según el caso.

<!-- INICIO:K4 -->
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
<!-- FIN:K4 -->

---

## 5. Diseño de casos

Fuente: `evidence/diseno-casos-REQ-04.md`. Los casos se derivaron de las cláusulas de §4 **antes** de implementarlos, y sus IDs son los que lleva cada test en su `@DisplayName` o su título.
**El esperado es el contrato**, nunca "lo que haga el sistema". Si la observación lo contradice, el test queda en FAIL y se registra un hallazgo `H-#` (§8).
Oráculos: `JDBC` es la conexión propia del test a PostgreSQL; `Mailpit`, la API del buzón; `IdP`, el 2.º Keycloak; `Contrato`, `contracts/organizations-api.json`; `UI`, lo que muestra el navegador.
La prioridad P1 cubre los mínimos del enunciado; P2 completa contratos y riesgos. **Se implementaron los 47 casos**.

### 5.1 S1: Keycloak ↔ PostgreSQL (K1). Driver: cliente HTTP admin. Oráculo: JDBC.

<!-- INICIO:CASOS-S1 -->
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
<!-- FIN:CASOS-S1 -->

### 5.2 S3: Keycloak ↔ SMTP/Mailpit (K3, +K1). Driver: cliente HTTP admin. Oráculo: Mailpit + JDBC.

<!-- INICIO:CASOS-S3 -->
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
<!-- FIN:CASOS-S3 -->

### 5.3 S4: Keycloak ↔ IdP OIDC (K4, +K1, +K3). Driver: Playwright. Oráculo: JDBC + IdP + UI.

Configuración común: el realm consumidor tiene la organización `acme` (dominio `acme.test`) y el IdP OIDC `corp`, vinculado con *auto-membership* y membresía `UNMANAGED`. El IdP es un 2.º contenedor Keycloak con el realm `corp`.

<!-- INICIO:CASOS-S4 -->
| ID | Sub-est. | Conector | Aspecto | Técnica | Entradas | Resultado esperado | Cláusula | Prio. |
|---|---|---|---|---|---|---|---|---|
| I1 | S4 | K4 | Conectividad | *Smoke* | Crear el IdP desde la URL de descubrimiento del 2.º Keycloak (alias de red); abrir el login del consumidor y pulsar `corp` | IdP creado. El navegador llega al `authorization_endpoint` del **host del IdP** (formulario de login del realm `corp`) | K4-01 | P1 |
| I2 | S4 | K4+K1 | Interfaz | Escenario feliz | Usuario `ana@acme.test`, `email_verified=true` en el IdP; login por broker | El navegador vuelve autenticado al consumidor. JDBC: 1 usuario `ana@acme.test` y 1 fila en `USER_GROUP_MEMBERSHIP` con el grupo de `acme` y `MEMBERSHIP_TYPE='UNMANAGED'` | K4-02, K1-10 | P1 |
| I3 | S4 | K4+K1 | Interfaz / datos | Regla documentada (dominio que no coincide) | `bob@otra.test` (verificado), *review profile* desactivado | El login termina. JDBC: el usuario existe y tiene **0** membresías en `acme` | K4-03 | P2 |
| I4 | S4 | K4+K1 | Interfaz / datos | Validación en la revisión de perfil | `ana2@acme.test`; en *review profile* se cambia el email a `ana2@otra.test` | UI: "Email domain does not match any domain from the organization". JDBC: 0 usuarios `ana2@otra.test` y 0 membresías nuevas | K4-04 | P1 |
| I5 | S4 | K4+K3+K1 | Interfaz | Regla documentada (email no verificado) | `carl@acme.test` con `email_verified=false` y *Trust Email* activo | UI: página de verificación de email. Mailpit: 1 correo de verificación para `carl@acme.test`. JDBC: 0 membresías antes de seguir el enlace y 1 después | K4-05 | P2 |
| I6 | S4 | K4 | Falla: la parte cae en el *back-channel* | Playwright retiene la redirección de vuelta al consumidor (`page.route`), se pausa el contenedor del IdP y se libera la redirección | Login de `dora@acme.test` | UI: página de error del consumidor en **≤ 5 s + 10 s de margen** (`socket-timeout` por defecto). JDBC: 0 usuarios `dora@acme.test` y 0 membresías | K4-07, K4-08 | P1 |
| I7 | S4 | K4+K3+K1 | Interfaz | Regla documentada (la invitación prevalece) | Invitar a `dan@otra.test` (dominio ajeno); `dan@otra.test` entra por `corp` | JDBC: 1 membresía `UNMANAGED` en `acme` y 0 filas en `ORG_INVITATION` para `dan@otra.test` | K4-06, K1-11 | P2 |
<!-- FIN:CASOS-S4 -->

**Desvío en la implementación de I6.** Pausar el IdP desde un `page.route` no inyectaba la falla, porque Playwright no intercepta las redirecciones 302. La versión final pone Toxiproxy delante del *back-channel* y activa un *toxic* `timeout` justo antes de enviar las credenciales. El esperado no cambió (§8.3).

### 5.4 S2: contrato `keycloak-admin-client` ↔ Admin REST (K2), en ambos lados

Consumidor: vitest con los métodos reales del cliente contra un *stub* generado del contrato. Proveedor: *replay* de las mismas interacciones contra el Keycloak del contenedor.
Comparación **por tipo** más **reglas**: códigos exactos, cabecera `Location` con el patrón `…/organizations/{uuid}` y `errorMessage` como string no vacío.

<!-- INICIO:CASOS-S2 -->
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
<!-- FIN:CASOS-S2 -->

### 5.5 Flujos de negocio (tres o más componentes). Driver: Playwright + cliente admin. Oráculo: JDBC + Mailpit + UI.

<!-- INICIO:CASOS-B -->
| ID | Sub-est. | Conectores | Aspecto | Técnica | Entradas | Resultado esperado | Cláusula | Prio. |
|---|---|---|---|---|---|---|---|---|
| B1 | Flujo (cliente admin, Keycloak, PostgreSQL, SMTP, navegador) | K2, K3, K1 | Negocio | **Escenario principal** | El admin crea la org `flujo-b1` → invita a `eva@acme.test` (sin usuario) → Playwright abre el enlace del correo → se registra con el mismo email | Mailpit: **1** correo. UI: registro completado. JDBC: usuario `eva@acme.test`, 1 membresía `UNMANAGED` en `flujo-b1` y **0** filas en `ORG_INVITATION` para `eva@acme.test` | K1-10, K1-11, K3-01, K3-03 | P1 |
| B2 | Flujo (navegador, Keycloak, IdP, PostgreSQL) | K4, K1 | Negocio | **Flujo de error** (configuración fijada como en S4) | `eve@acme.test` entra por `corp` y en *review profile* cambia el email a `eve@otra.test` | UI: mensaje de error de dominio, el usuario no entra. JDBC: 0 usuarios `eve@otra.test` y 0 membresías en la org | K4-04 | P1 |
| B3 | Flujo (cliente admin, Keycloak, PostgreSQL, SMTP, navegador) | K2, K3, K1 | Negocio | Flujo de error alterno | Invitar a `fer@acme.test` → el admin borra la invitación (`DELETE …/invitations/{id}`) → Playwright abre el enlace del correo | UI: "The link you clicked is no longer valid…" (`staleInviteOrgLink`, **[Suposición]** `themes/.../messages_en.properties:606`). JDBC: 0 membresías | K1-11, K3-03 | P2 |
| B4 | Flujo (cliente admin, Keycloak, PostgreSQL, SMTP, navegador) | K2, K3, K1 | Negocio | Falla en una parte dentro del flujo (la parte no responde) | Como B1, pero el SMTP no responde (Toxiproxy `timeout`, *timeouts* del realm 2 s) en el paso "invitar"; luego restaurar, reintentar y completar el registro | Admin: 500 "Failed to send invite email" en ≤ 7 s y 0 invitaciones; tras restaurar: reintento 204, 1 correo, registro y 1 membresía `UNMANAGED` | K3-06, K3-07, K3-08, K1-10 | P2 |
| B5 | Flujo (navegador, Keycloak, PostgreSQL, SMTP) | K1 (+K3) | Negocio | Falla en una parte dentro del flujo (BD caída al aceptar); **último test** | Invitar a `hal@acme.test`, abrir el enlace, llenar el registro y deshabilitar el proxy de K1 justo antes de enviarlo | Error visible en ≤ 30 s; al restaurar: sin usuario ni membresía a medias; la invitación sigue pendiente | K1-12 | P2 |
<!-- FIN:CASOS-B -->

**Variantes ejecutadas.** Comparten la cláusula del caso base:
- `D14[reset_peer]` y `D14[bd_caida]`.
- `M6[rechaza]`, `M6[no_esta]` y `M6[conexion_cortada]`.
- C1b, C4b, C5b, C6b y C7b: interacciones extra del contrato.
- `C-T.fix`: demostración de la corrección de C-T; no es un caso del contrato.

### 5.6 Mínimos del enunciado (§3.3) con los IDs definitivos

<!-- INICIO:MINIMOS -->
| Exigencia | Casos | ¿Cubierto con P1? |
|---|---|---|
| Prueba de conectividad para **cada** conector | K1: **D1**; K2: **C1**; K3: **M1**; K4: **I1** (K5 es residual, sin caso) | ✅ |
| Interfaz y datos, **incluidos valores límite que cruzan un conector** | D2, **D3/D4** (255/256), D5, D7–D9, M2, M3, M8, I2–I5, C3–C5 | ✅ (D2, D3, D4, D5, M2, I2, I4) |
| Contrato en un conector, verificado **en ambos lados** | **K2**: C1–C8, A1–A3, C-T (consumidor vitest + proveedor *replay*) | ✅ |
| Inyección de **≥ 3 fallas**: parte que falla, parte que no responde, conexión cortada | Parte que falla: **M6** (SMTP detenido), **I6** (IdP pausado). No responde: **D13** (BD), **M7** (SMTP), **C-T** (Keycloak, lado consumidor). Conexión cortada: **D14** (`reset_peer`) | ✅ 6 fallas en P1: D13, D14, M6, M7, I6, C-T |
| **Dos flujos** que crucen ≥ 3 componentes: principal y de error | **B1** (cliente admin, Keycloak, PostgreSQL, SMTP + navegador), **B2** (navegador, Keycloak, IdP, PostgreSQL) | ✅ |
| Cada caso con ID, sub-estructura, conector, aspecto, técnica, entradas y resultado esperado | Columnas de §2 (+ cláusula y prioridad) | ✅ |
<!-- FIN:MINIMOS -->

### 5.7 Trazabilidad cláusula → casos

Cada una de las 46 cláusulas tiene al menos un caso.

<!-- INICIO:TRAZ-CLAUSULAS -->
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
<!-- FIN:TRAZ-CLAUSULAS -->

---

## 6. Entorno, implementación y ejecución

Fuentes: `evidence/arnes-REQ-05.md`, `evidence/runner-REQ-11.md`, `results/versiones-herramientas.txt`, `README.md` de `delivery2/`.

### 6.1 Herramientas y versiones

| Herramienta | Versión (fijada) | Para qué |
|---|---|---|
| Docker Desktop (WSL2) | cliente/servidor 29.8.2, Compose v5.5.1 | Único requisito del host: no hace falta JDK, Maven ni Node en Windows |
| Imagen `it` (runner) | `maven:3.9.11-eclipse-temurin-21` + Playwright 1.65.1 (Chromium) | Maven 3.9.11, JDK 21, Testcontainers dentro de un contenedor con el socket de Docker montado |
| JUnit / Testcontainers | 6.1.3 / 2.0.5 (+ módulo Toxiproxy) | Tests, entorno efímero y Ryuk para la limpieza |
| PostgreSQL | `postgres:17.6-alpine` (por digest) | Parte real de K1 |
| Keycloak | `team-f/keycloak:999.0.0-SNAPSHOT-d22c7c58` | Sistema bajo prueba. La misma imagen hace también de IdP en un 2.º contenedor. |
| Mailpit | `axllent/mailpit:v1.33.1` (modo *chaos*) | Sustituto del SMTP y oráculo (API REST) |
| Toxiproxy | `ghcr.io/shopify/toxiproxy:2.12.0` | Inyector de fallas en K1, K3 y el *back-channel* de K4 |
| Driver JDBC | `org.postgresql` 42.7.15 | Oráculo de K1 |
| Playwright-Java | 1.65.1, Chrome Headless Shell 159 | Driver del usuario: registro, *broker*, revisión de perfil |
| vitest (imagen `ui-contract`) | `node:24.22.2`, pnpm 11.1.1 | Lado consumidor del contrato K2, con el código fuente real del cliente |

### 6.2 Cómo se crea el entorno (Testcontainers, sin puertos fijos)

```
 test ──HTTP (puerto mapeado)──▶ keycloak ──K1──▶ toxiproxy:8666 ──▶ postgres:5432
                                          └─K3──▶ toxiproxy:8667 ──▶ mailpit:1025
                                          └─K4 back-channel──▶ toxiproxy:8668 ──▶ idp:8080
 test ──JDBC (puerto mapeado, SIN Toxiproxy)──▶ postgres        oráculo de K1
 test ──HTTP (puerto mapeado)──▶ mailpit /api/v1                oráculo de K3
 Playwright/Chromium ──▶ keycloak / idp por sus puertos mapeados (front-channel de K4)
```

- Cada suite crea su **red Docker propia**. Las direcciones salen de `getHost()` + `getMappedPort()` o de alias internos de esa red. Los únicos puertos escritos (`postgres:5432`, `toxiproxy:8666`…) son **internos** de la red.
- **E0.1** mostró por qué importa. Con el oráculo JDBC apuntando a `5432` del host, **respondió otro PostgreSQL** de la máquina (`password authentication failed for user "kc"`) y todos los tests que lo usan quedaron en ERROR. Es el E1.1 del laboratorio (`results/s1/20261201-164034-E0.1/`).
- No hay `docker compose up` previo para las dependencias: Compose solo construye la imagen del runner.
- Ryuk limpia aunque la JVM muera. El runner comprueba **fuera de la JVM** que no quedó ningún contenedor.

### 6.3 Aislamiento de los datos entre tests

- **Realm nuevo por test** (`<id del caso>-<8 hex>`, p. ej. `d12-1a2b3c4d`), creado en `@BeforeEach` y borrado en `@AfterEach`. Organizaciones, usuarios, IdP e invitaciones de un test no existen en otro.
- **Los oráculos filtran por `REALM_ID`** o por el ID o nombre únicos del caso (`dup-d11`, `m6@acme.test`), nunca por "la última fila".
- **`ROLLBACK` no sirve**: Keycloak y el oráculo usan conexiones distintas, cada una con su *commit* (laboratorio §3.3). La limpieza es explícita: se borra el realm.
- **Buzón vaciado** antes de cada test de S3, S4 y B#, y el oráculo filtra además por destinatario.
- **Toxiproxy en estado sano** antes y después de cada test (`Env.resetFaults()`). El *chaos* de Mailpit se reinicia.
- Los tests que dejan una parte en mal estado (D13, D14) tienen **su propio entorno** (`Env.isolated`). Dentro de él, el más destructivo va al final.
- **Repetibilidad**: dos corridas seguidas dieron veredictos **idénticos** en cada suite (`results/s1/matriz-experimentos.txt`, columnas intacta-1 e intacta-2; ídem en s3, s4, s2 y flujos).

### 6.4 Un comando por suite, con veredicto por test

```powershell
cd delivery2
pwsh ./run-tests.ps1                         # las 6 suites: s1, s3, s4, s2-proveedor, s2-consumidor, flujos
pwsh ./run-tests.ps1 -Suite s1               # una suite (ídem s3, s4, s2-proveedor, s2-consumidor, flujos)
pwsh ./run-tests.ps1 -Experiment E3.2 -ExperimentSuite s3   # inyectar un experimento en una suite
```

| Suite | Lo que ejecuta (`docker compose run --rm …`) | Crea y destruye | Veredicto desde |
|---|---|---|---|
| `s1` | `it mvn -B test -Dgroups=s1` | Red, PostgreSQL, Toxiproxy, Mailpit, Keycloak | XML de Surefire |
| `s3` | `it mvn -B test -Dgroups=s3` | ídem | XML de Surefire |
| `s4` | `it mvn -B test -Dgroups=s4` | ídem + IdP + Chromium | XML de Surefire |
| `s2-proveedor` | `it mvn -B test -Dgroups=s2` | ídem | XML de Surefire |
| `s2-consumidor` | `--profile contract … ui-contract` (vitest) | nada externo (*stub* del contrato) | JUnit de vitest |
| `flujos` | `it mvn -B test -Dgroups=flujos` | ídem + IdP + Chromium | XML de Surefire |

Reglas del runner, heredadas de la entrega 1:
- Cada test debe empezar por un ID de §5 o por una variante suya. Un test sin ID, con un ID desconocido, repetido dentro de la suite u omitido da **ERROR**.
- Un FAIL que corresponde a un hallazgo se anota `[H-#]` y **sigue siendo FAIL**.
- Exit: 0 si todo es PASS, 1 si hay algún FAIL, 2 si hay algún ERROR. Sin `|| true` ni `echo` como sustituto.

Por cada corrida se guarda `results/<fecha>/<suite>/` con `veredictos.txt`, `mvn.log`, los logs de cada contenedor, lo observado por los oráculos (`*-observado.txt`) y las capturas y trazas de Playwright.

Verificación del runner (`results/runner-experimento-E3.2.txt`, `results/runner-sin-docker.txt`):
- **Inyectar E3.2 solo en s3**: el diff de los 71 veredictos contra la base es **solo** `PASS M7 → FAIL M7`, con exit 1.
- **Sin Docker**: las suites dan ERROR "Docker no disponible" y exit 2. Ninguna da PASS.

### 6.5 Evidencia: corrida de referencia `results/20261201-193625/`

| Suite | Resultado | Duración |
|---|---|---|
| s1 | FAIL: 10 PASS, 6 FAIL [H-1, H-2, H-3] | 161 s |
| s3 | FAIL: 9 PASS, 1 FAIL [H-4, H-5] | 81 s |
| s4 | FAIL: 5 PASS, 2 FAIL [H-6, H-7] | 141 s |
| s2-proveedor | **PASS**: 16/16 | 78 s |
| s2-consumidor | FAIL: 16 PASS, 1 FAIL [H-8] | 17 s |
| flujos | FAIL: 3 PASS, 2 FAIL [H-9] | 98 s |
| **Global** | **71 veredictos: 59 PASS, 12 FAIL, 0 ERROR, exit 1** | **576 s** |

**Los 12 FAIL son hallazgos confirmados** (H-1 a H-9, §8). Conservan el esperado del contrato: no se ajustaron al comportamiento observado ni se desactivaron.
Hay 71 veredictos para 47 casos porque el contrato K2 se verifica en los dos lados (15 interacciones en cada uno, más C6b solo en el proveedor) y porque D14 y M6 tienen variantes.

Veredicto por test (copiado de `results/20261201-193625/resumen.txt`):

<!-- INICIO:VEREDICTOS -->
| Suite | Veredicto | ID | Hallazgo | Descripción (tal como la imprime el runner) |
|---|---|---|---|---|
| s1 | **PASS** | D1 |  | conectividad: Keycloak migró el esquema de Organizations en la BD efímera |
| s1 | **PASS** | D2 |  | interfaz: crear sin alias deja ALIAS=NAME, ENABLED y un grupo interno de tipo organización |
| s1 | **PASS** | D3 |  | límite: nombre de 255 caracteres cruza K2→K1 y se almacena íntegro |
| s1 | **FAIL** | D4 | H-1 | límite: nombre de 256 caracteres se rechaza con 400 y sin filas nuevas |
| s1 | **PASS** | D5 |  | datos: texto no ASCII ida y vuelta API→BD→API sin pérdida |
| s1 | **PASS** | D6 |  | interfaz: nombre con espacio y sin alias se rechaza con 400 (el alias heredado es inválido) |
| s1 | **FAIL** | D7 | H-1 | límite: description de 4000 se guarda íntegra y la de 4001 se rechaza con 400 sin filas |
| s1 | **FAIL** | D8 | H-1 | límite: redirectUrl de 2048 se guarda íntegra y la de 2049 se rechaza con 400 sin filas |
| s1 | **FAIL** | D9 | H-1 | límite: alias de 255 se guarda íntegro y el de 256 se rechaza con 400 sin filas |
| s1 | **PASS** | D10 |  | datos: un dominio no se comparte entre organizaciones (regla que el esquema no impone) |
| s1 | **PASS** | D11 |  | error: segundo alta con el mismo nombre responde 409 y queda 1 fila |
| s1 | **FAIL** | D12 | H-2 | concurrencia: 10 altas simultáneas del mismo nombre → 1 fila, un 201, el resto 409 (5 rondas) |
| s1 | **FAIL** | D13 | H-3 | falla: la BD no responde (toxic timeout) → 5xx en ≤ 30 s; al quitarla vuelve y sin filas parciales |
| s1 | **PASS** | D14[bd_caida] |  | falla: conexión cortada (reset_peer) o BD caída (proxy deshabilitado) → 5xx en ≤ 30 s y sin filas parciales |
| s1 | **PASS** | D14[reset_peer] |  | falla: conexión cortada (reset_peer) o BD caída (proxy deshabilitado) → 5xx en ≤ 30 s y sin filas parciales |
| s1 | **PASS** | D15 |  | interfaz: agregar un usuario existente crea 1 membresía UNMANAGED en el grupo de la org; repetir da 409 |
| s3 | **PASS** | M1 |  | conectividad: invitar entrega exactamente un correo al buzón del destinatario |
| s3 | **PASS** | M2 |  | datos: el email se normaliza (trim + minúsculas) en el destinatario real y en ORG_INVITATION |
| s3 | **PASS** | M3 |  | interfaz: el enlace del correo es INVITE_LINK y lleva a registro (nuevo) o a confirmar (existente) |
| s3 | **PASS** | M4 |  | negativo: invitación pendiente o ya miembro → 409 y ningún correo nuevo |
| s3 | **PASS** | M5 |  | negativo: email inválido → 400, ningún correo y ninguna fila en ORG_INVITATION |
| s3 | **PASS** | M6[conexion_cortada] |  | falla: SMTP rechaza / no está / corta la conexión → 500 sin invitación pendiente; el reintento entrega |
| s3 | **PASS** | M6[no_esta] |  | falla: SMTP rechaza / no está / corta la conexión → 500 sin invitación pendiente; el reintento entrega |
| s3 | **PASS** | M6[rechaza] |  | falla: SMTP rechaza / no está / corta la conexión → 500 sin invitación pendiente; el reintento entrega |
| s3 | **PASS** | M7 |  | falla/tiempo: SMTP que no responde → 500 en ≤ timeout del realm (2 s) + 5 s; ningún correo |
| s3 | **FAIL** | M8 | H-4,H-5 | límite cruzado K3+K1: redirectUrl de 2048 → nunca un correo enviado sin su fila en ORG_INVITATION |
| s4 | **PASS** | I1 |  | conectividad: Keycloak lee el descubrimiento del IdP por K4 y el navegador llega a su authorization_endpoint |
| s4 | **PASS** | I2 |  | interfaz: login por broker con email del dominio, verificado → usuario creado y 1 membresía UNMANAGED |
| s4 | **FAIL** | I3 | H-6 | datos: email de un dominio ajeno (review profile en 'missing') → el login termina, pero sin membresía |
| s4 | **PASS** | I4 |  | datos: en review profile, cambiar el email a otro dominio → error de dominio, sin usuario ni membresía |
| s4 | **PASS** | I5 |  | interfaz: email no verificado → se pide verificación por correo; la membresía aparece solo después |
| s4 | **PASS** | I6 |  | falla: el IdP deja de responder en el back-channel → página de error en ≤ 15 s, 0 usuarios y 0 membresías |
| s4 | **FAIL** | I7 | H-7 | interfaz: una invitación prevalece: invitado de dominio ajeno entra por el IdP → miembro UNMANAGED e invitación borrada |
| s2-proveedor | **PASS** | A1 |  | crear con alias reservado '*' → 400 {errorMessage} |
| s2-proveedor | **PASS** | A2 |  | crear con nombre duplicado → 409 {errorMessage} (no declarado en @APIResponses, PC-1) |
| s2-proveedor | **PASS** | A3 |  | renombrar a un nombre existente → 409 {errorMessage} |
| s2-proveedor | **PASS** | C1 |  | listar organizaciones de un realm sin organizaciones |
| s2-proveedor | **PASS** | C1b |  | listar organizaciones con datos |
| s2-proveedor | **PASS** | C2 |  | contar organizaciones |
| s2-proveedor | **PASS** | C3 |  | crear organización: 201 y Location con el id |
| s2-proveedor | **PASS** | C4 |  | obtener una organización existente (tipos de los campos que usa la UI) |
| s2-proveedor | **PASS** | C4b |  | obtener una organización inexistente: 404 y el cliente devuelve null |
| s2-proveedor | **PASS** | C5 |  | invitar por email con FormData (multipart) y client_id en la query |
| s2-proveedor | **PASS** | C5b |  | invitar a un usuario existente con FormData (id) |
| s2-proveedor | **PASS** | C6 |  | listar invitaciones de una organización |
| s2-proveedor | **PASS** | C6b |  | la ruta de invitaciones que cita la documentación (/orgs/…) no existe en el proveedor |
| s2-proveedor | **PASS** | C7 |  | actualizar una organización |
| s2-proveedor | **PASS** | C7b |  | borrar una organización |
| s2-proveedor | **PASS** | C8 |  | agregar un miembro: el cuerpo es el id del usuario como texto |
| s2-consumidor | **PASS** | A1 |  | crear con alias reservado '*' → 400 {errorMessage} |
| s2-consumidor | **PASS** | A2 |  | crear con nombre duplicado → 409 {errorMessage} (no declarado en @APIResponses, PC-1) |
| s2-consumidor | **PASS** | A3 |  | renombrar a un nombre existente → 409 {errorMessage} |
| s2-consumidor | **PASS** | C1 |  | listar organizaciones de un realm sin organizaciones |
| s2-consumidor | **PASS** | C1b |  | listar organizaciones con datos |
| s2-consumidor | **PASS** | C2 |  | contar organizaciones |
| s2-consumidor | **PASS** | C3 |  | crear organización: 201 y Location con el id |
| s2-consumidor | **PASS** | C4 |  | obtener una organización existente (tipos de los campos que usa la UI) |
| s2-consumidor | **PASS** | C4b |  | obtener una organización inexistente: 404 y el cliente devuelve null |
| s2-consumidor | **PASS** | C5 |  | invitar por email con FormData (multipart) y client_id en la query |
| s2-consumidor | **PASS** | C5b |  | invitar a un usuario existente con FormData (id) |
| s2-consumidor | **PASS** | C6 |  | listar invitaciones de una organización |
| s2-consumidor | **PASS** | C7 |  | actualizar una organización |
| s2-consumidor | **PASS** | C7b |  | borrar una organización |
| s2-consumidor | **PASS** | C8 |  | agregar un miembro: el cuerpo es el id del usuario como texto |
| s2-consumidor | **FAIL** | C-T | H-8 | tiempo: si Keycloak no responde, el cliente creado como en la Admin UI reporta error en ≤ 10 s |
| s2-consumidor | **PASS** | C-T.fix |  | corrección propuesta (no aplicada en producción): el mismo cliente con timeout 5000 rechaza a tiempo |
| flujos | **FAIL** | B1 | H-9 | principal: el admin invita, llega 1 correo, el usuario se registra por el enlace y queda como miembro |
| flujos | **PASS** | B2 |  | error: login por broker; en la revisión de perfil el email pasa a un dominio ajeno → rechazo visible, sin usuario ni membresía |
| flujos | **PASS** | B3 |  | error alterno: el admin revoca la invitación; el enlace del correo muestra 'enlace inválido' y no hay membresía |
| flujos | **FAIL** | B4 | H-9 | falla: el SMTP no responde al invitar → error al admin en ≤ 7 s sin invitación; al restaurar, el reintento y el flujo completan |
| flujos | **PASS** | B5 |  | falla: PostgreSQL cae al enviar el registro → error visible en ≤ 30 s; al restaurar, sin usuario ni membresía a medias |
<!-- FIN:VEREDICTOS -->

**Extractos de lo observado por los oráculos** (`results/20261201-193625/<suite>/*-observado.txt`):

```
D4  POST fuera de límite 500 en 30 ms {"error":"unknown_error",...} | filas ORG 0→0, grupos de organización 0→0
D12 ronda 1: respuestas {201=1, 409=1, 500=8}, filas ORG=1   ·  rondas 2-5: {201=1, 500=9}, filas ORG=1
D13 con falla en K1 (Toxiproxy): POST -1 en 35005 ms sin respuesta en 35000 ms
M2  enviado="  M2.User@ACME.test " invite 204 | destinatario real=m2.user@acme.test | ORG_INVITATION=[{email=m2.user@acme.test}]
M7  timeouts SMTP del realm=2000 ms, SMTP sin respuesta: invite 500 en 2038 ms | límite 7000 ms | correos=0
M8  invite 500 en 92 ms | correos=1 (largo del enlace enviado=3536) | filas ORG_INVITATION=[]
I2  ... membresías=[{membership_type=UNMANAGED}] | POST token llegó al IdP desde 172.24.0.2 (Toxiproxy=172.24.0.2)
I6  back-channel del IdP sin respuesta (toxic timeout en toxiproxy:8668): página en 5148 ms
B1  invite 204 en 345 ms | correos=1 | registro por el enlace=true | membresías=[{membership_type=MANAGED}] | invitaciones pendientes=0
B5  BD caída al enviar el registro: página en 94 ms | Keycloak volvió=true | usuarios=0 | membresías=[] | invitaciones pendientes=1
C-T [vitest] cliente como en la Admin UI: sin respuesta en 10000 ms  ·  C-T.fix: con timeout 5000 rechazó (TimeoutError) en 5002 ms
```

**Capturas del driver de navegador** (corrida de referencia):

<p><img src="../results/20261201-193625/s4/I4-error-dominio.png" alt="I4" width="48%"> <img src="../results/20261201-193625/flujos/B1-final.png" alt="B1" width="48%"></p>

*Izquierda*: I4. En la revisión de perfil del *broker*, el email cambiado a `ana2@otra.test` se rechaza con "Email domain does not match any domain from the organization". *Derecha*: B1. El invitado `eva@acme.test` terminó el registro desde el enlace del correo y llegó a su consola de cuenta (la membresía se verifica en la BD).
Cada flujo deja además una traza de Playwright (`B#-trace.zip`, se abre con `npx playwright show-trace`).

### 6.6 Cada test puede fallar: experimentos "romper a propósito"

Cada experimento es una propiedad de la corrida (`-Dexperiment=E#.#`) que se revierte con solo no pasarla. Ninguno edita código de producción, salvo E2.3, que hizo un cambio temporal en el cliente JS y lo revirtió (`git diff` vacío).
Matrices: `results/{s1,s3,s4,s2,s2-consumidor,flujos}/matriz-experimentos.txt`.

| Exp. | Qué se rompe | Qué se puso en rojo | Lección |
|---|---|---|---|
| E0.1 | Oráculo JDBC con `5432` escrito a mano | Todo lo que consulta la BD queda en ERROR | Una dirección fija llega a **otra** base de datos |
| E1.2 | `org.name` → `varchar(200)` (un solo lado) | Solo D3 (500 en vez de 201) | Límites duplicados que se desalinean |
| E1.3 | `DROP CONSTRAINT uk_org_name` | D12, ahora con 8 y 10 filas duplicadas | La restricción de la BD es la única defensa ante la carrera |
| E1.4 / E1.6 / E1.8 / E1.9 / E1.10 | *Triggers* que alteran nombre, tipo de membresía, dominio o codificación; quitar `org_invitation` | D2, D3, D11 / D15 / D1 / D10 / D5 | El oráculo al otro lado ve lo que la API no ve |
| E1.7 | K1 sin Toxiproxy | D13, D14 y B5 | El inyector debe estar en el camino |
| E3.1 | Puerto SMTP sin servidor | M1–M4, M6; **M8 pasa a verde** | Confirma que H-4 es "envío exitoso + *commit* fallido" |
| E3.2 | *Timeouts* SMTP a 30 s | Solo M7 | Keycloak espera a la parte lenta |
| E3.3 | El oráculo de M2 deja de normalizar | Solo M2 | El oráculo mira el buzón, no la petición |
| E4.1 | Organización sin dominio | I4, I5, B2 (I3 e I7 cambian de motivo) | Confirma la causa de H-6 y H-7 |
| E4.2 | *Back-channel* por la URL pública | I6 y, tras el refuerzo, I2 | La separación de canales no la impone la red (X5, §7) |
| E4.4 | `authorizationUrl` con el alias interno | Todo S4 (`ERR_NAME_NOT_RESOLVED`) | El *front-channel* exige la dirección pública |
| E2.1 / E2.2 | Contrato con `alias→slug` / regla demasiado fuerte | C1b y C4 / C4 (proveedor) | Un cambio del proveedor se detecta sin el consumidor |
| E2.3 | Cliente con `clientId` en vez de `client_id` | C5 (consumidor) | Un cambio del consumidor se detecta sin el proveedor |
| E5.1 | En B1, el usuario se crea por la API y no sigue el enlace | B1 (3 discrepancias) | Saltarse la aceptación se detecta |

**Limitación declarada.** D6, M5 y B3 solo se vieron fallar con E0.1, por su oráculo y no por su aserción principal.
Sus reglas (alias sin espacios, formato del email, enlace revocado) las decide Keycloak **antes** de cruzar el conector. Ningún cambio del lado de la otra parte puede ponerlas en rojo sin modificar código de producción.

---

## 7. Adecuación

Fuentes: `evidence/adecuacion-REQ-12.md` y `results/cobertura-final.md`. La cobertura la genera `scripts/cobertura.py` a partir de los logs y las estadísticas de la corrida de referencia, no a mano. El enunciado no fija umbral: lo que se evalúa es el análisis.

### 7.1 Cómo se mide la cobertura de interacción (no es cobertura de código)

| Conector | Denominador | Numerador (evidencia de la corrida) |
|---|---|---|
| K2 | Las 22 operaciones de `keycloak-admin-client` para organizaciones (`organizations.ts`, parseado por el script) | Peticiones en el *access log* HTTP de Keycloak, por método, plantilla de ruta y código |
| K1 | Las tablas de la interfaz de K1, más `realm` y `redirect_uris` | `pg_stat_user_tables` (insert/update/delete) al cerrar cada entorno |
| K3 | Plantillas que emite el flujo de organizaciones | Buzón de Mailpit, registrado antes de cada vaciado |
| K4 | Endpoints OIDC del IdP, por canal | *Access log* del IdP. El canal se deduce de la IP de origen: Toxiproxy = *back-channel*; puerta de enlace = navegador. |
| Flujos | Flujos identificados en el diseño | Veredictos B# |

### 7.2 K2: 14 de 22 operaciones del cliente ejercitadas contra el proveedor real

<!-- INICIO:COB-K2 -->
| Operación del cliente | Método | Ruta | Peticiones | Códigos observados |
|---|---|---|---|---|
| `find` | GET | `…/organizations` | 5 | 200×5 |
| `count` | GET | `…/organizations/count` | 1 | 200×1 |
| `findOne` | GET | `…/organizations/{id}` | 11 | 200×10, 404×1 |
| `create` | POST | `…/organizations` | 108 | 200×1, 201×51, 400×3, 409×3, 500×50 |
| `delById` | DELETE | `…/organizations/{id}` | 1 | 204×1 |
| `updateById` | PUT | `…/organizations/{id}` | 10 | 204×9, 409×1 |
| `listMembers` | GET | `…/organizations/{orgId}/members` | 1 | 200×1 |
| `addMember` | POST | `…/organizations/{orgId}/members` | 4 | 201×3, 409×1 |
| `delMember` | DELETE | `…/organizations/{orgId}/members/{userId}` | 0 | **no ejercitada** |
| `getMember` | GET | `…/organizations/{orgId}/members/{userId}` | 0 | **no ejercitada** |
| `updateMembershipType` | PUT | `…/organizations/{orgId}/members/{userId}/membership-type` | 0 | **no ejercitada** |
| `memberOrganizations` | GET | `…/organizations/members/{userId}/organizations` | 0 | **no ejercitada** |
| `invite` | POST | `…/organizations/{orgId}/members/invite-user` | 23 | 204×14, 400×1, 409×2, 500×6 |
| `inviteExistingUser` | POST | `…/organizations/{orgId}/members/invite-existing-user` | 2 | 204×2 |
| `listIdentityProviders` | GET | `…/organizations/{orgId}/identity-providers` | 0 | **no ejercitada** |
| `linkIdp` | POST | `…/organizations/{orgId}/identity-providers` | 8 | 204×8 |
| `updateIdentityProviderLink` | PUT | `…/organizations/{orgId}/identity-providers/{alias}` | 8 | 204×8 |
| `unLinkIdp` | DELETE | `…/organizations/{orgId}/identity-providers/{alias}` | 0 | **no ejercitada** |
| `listInvitations` | GET | `…/organizations/{orgId}/invitations` | 2 | 200×2 |
| `findInvitation` | GET | `…/organizations/{orgId}/invitations/{invitationId}` | 0 | **no ejercitada** |
| `resendInvitation` | POST | `…/organizations/{orgId}/invitations/{invitationId}/resend` | 0 | **no ejercitada** |
| `deleteInvitation` | DELETE | `…/organizations/{orgId}/invitations/{invitationId}` | 1 | 204×1 |
<!-- FIN:COB-K2 -->

**Análisis.**
- Además, el *access log* registró una petición que **no** corresponde a ninguna operación del cliente: `GET …/orgs/{id}/invitations` → 404, de C6b (la ruta que cita la documentación, PC-3).
- En `create` aparece un **200**: es la petición colgada de D13, que el *access log* registró como 200 aunque el cliente nunca recibió respuesta (O-1, §8.2).
- Las 8 operaciones no ejercitadas quedan fuera de la selección (gestión de miembros ya creados, lecturas, desvincular IdP).
- La ausencia más relevante es `resendInvitation`. Tiene su propia rama de envío síncrono (`OrganizationInvitationResource.java:428-449`), y un fallo de SMTP allí podría dejar la invitación en otro estado.
- `updateMembershipType` tampoco se ejercitó. Importa por **H-9**: cambiar `UNMANAGED`↔`MANAGED` cambia el borrado en cascada.
- En el lado consumidor, las 15 interacciones del contrato ejercitan el código real del cliente contra el *stub*. No aparecen aquí porque no llegan al proveedor.

### 7.3 K1, K3 y K4

K1: filas por tabla según PostgreSQL al cerrar cada entorno (insert/update/delete).

<!-- INICIO:COB-K1 -->
| Entorno | org | org_domain | org_invitation | user_group_membership | keycloak_group | user_entity | federated_identity | redirect_uris | realm |
|---|---|---|---|---|---|---|---|---|---|
| `flujos/k1-estadisticas-compartido.tsv` | 5/0/5 | 1/0/1 | 4/4/4 | 2/0/2 | 5/5/5 | 3/5/2 | 0/0/0 | 19/0/16 | 6/25/5 |
| `s1/k1-estadisticas-compartido.tsv` | 61/3/14 | 1/0/1 | 0/0/0 | 1/0/1 | 63/17/14 | 2/2/1 | 0/0/0 | 42/0/39 | 14/57/13 |
| `s1/k1-estadisticas-s1-fallas.tsv` | 0/0/0 | 0/0/0 | 0/0/0 | 0/0/0 | 0/0/0 | 1/1/0 | 0/0/0 | 12/0/9 | 4/17/3 |
| `s2-proveedor/k1-estadisticas-compartido.tsv` | 14/1/14 | 13/0/13 | 3/3/3 | 1/0/1 | 14/14/14 | 3/3/2 | 0/0/0 | 51/0/48 | 17/69/16 |
| `s3/k1-estadisticas-compartido.tsv` | 11/1/11 | 0/0/0 | 9/8/8 | 1/0/1 | 11/11/11 | 3/3/2 | 0/0/0 | 35/0/33 | 11/45/10 |
| `s4/k1-estadisticas-compartido.tsv` | 7/0/7 | 7/0/7 | 1/1/1 | 2/0/2 | 7/7/7 | 3/4/2 | 2/0/2 | 31/0/28 | 8/33/7 |
<!-- FIN:COB-K1 -->

- Todas las tablas de la interfaz de K1 tienen escrituras.
- En `s1-fallas` no se insertó nada en `org` ni en `keycloak_group`: D13 y D14 no dejaron datos a medias.
- `federated_identity` solo se escribe en s4: el *broker* crea identidad federada en el camino feliz (I2, I5). B2, I3, I4 e I6 la impiden, que es lo esperado.
- No se cubre el vencimiento de invitaciones (`EXPIRES_AT`), ni migraciones con datos previos.

K3: correos recibidos por plantilla (buzón de Mailpit).

<!-- INICIO:COB-K3 -->
| Suite | invitacion-registro | invitacion-usuario-existente | verificacion-email | invitacion-otro | otro |
|---|---|---|---|---|---|
| flujos | 4 | 0 | 0 | 0 | 0 |
| s2-proveedor | 2 | 1 | 0 | 0 | 0 |
| s3 | 8 | 1 | 0 | 0 | 0 |
| s4 | 1 | 0 | 1 | 0 | 0 |
<!-- FIN:COB-K3 -->

- No se cubre el correo de **reenvío** (`resendInvitation`).
- Los cuatro tipos de falla de K3 sí están cubiertos: rechazo por *chaos*, parte ausente, `reset_peer` y `timeout` (M6 ×3, M7, B4).

K4: endpoints del IdP por canal (*access log* del IdP).

<!-- INICIO:COB-K4 -->
| Suite | Canal | Endpoint | Peticiones |
|---|---|---|---|
| flujos | back-channel (Keycloak → Toxiproxy → IdP) | `GET /realms/{realm}/protocol/openid-connect/certs` | 1 |
| flujos | back-channel (Keycloak → Toxiproxy → IdP) | `POST /realms/{realm}/protocol/openid-connect/token` | 1 |
| flujos | front-channel (navegador, puerto mapeado) | `GET /realms/{realm}/protocol/openid-connect/auth` | 1 |
| flujos | front-channel (navegador, puerto mapeado) | `POST /realms/{realm}/login-actions/authenticate` | 1 |
| s4 | back-channel (Keycloak → Toxiproxy → IdP) | `GET /realms/{realm}/.well-known/openid-configuration` | 1 |
| s4 | back-channel (Keycloak → Toxiproxy → IdP) | `GET /realms/{realm}/protocol/openid-connect/certs` | 5 |
| s4 | back-channel (Keycloak → Toxiproxy → IdP) | `POST /realms/{realm}/protocol/openid-connect/token` | 6 |
| s4 | front-channel (navegador, puerto mapeado) | `GET /realms/{realm}/protocol/openid-connect/auth` | 7 |
| s4 | front-channel (navegador, puerto mapeado) | `POST /realms/{realm}/login-actions/authenticate` | 6 |
<!-- FIN:COB-K4 -->

- Se ejercitan **ambos canales** y todos los endpoints que usa el *broker*.
- No se cubren `userinfo` (desactivado a propósito, §8.3), el *logout* por *back-channel* ni el refresco de tokens.

### 7.4 Flujos y matriz conector × aspecto

<!-- INICIO:COB-FLUJOS -->
| Flujo | Test | Veredicto |
|---|---|---|
| Invitar a un usuario nuevo → correo → registro → miembro (principal) | B1 | FAIL |
| Broker con email de dominio ajeno → rechazo → sin membresía (error) | B2 | PASS |
| Enlace de invitación revocada (error alterno) | B3 | PASS |
| Falla de SMTP durante la invitación | B4 | FAIL |
| Falla de PostgreSQL al aceptar | B5 | PASS |
| Invitar a un usuario existente → confirma por action token → miembro (M3b solo abre la página de confirmación) | — | **no cubierto** |
| Invitación vencida (expiración) → enlace inválido | — | **no cubierto** |
| Broker con membresía MANAGED (cuenta federada desde la organización) | — | **no cubierto** |
<!-- FIN:COB-FLUJOS -->

<!-- INICIO:COB-MATRIZ -->
| Conector | conectividad | interfaz | datos / límite | error | tiempo | falla | contrato | flujo |
|---|---|---|---|---|---|---|---|---|
| K1 | D1✓ | D2✓ D6✓ D15✓ M3✓ I2✓ I3✗ I4✓ I5✓ I7✗ | D3✓ D4✗ D5✓ D7✗ D8✗ D9✗ D10✓ M2✓ M8✗ I3✗ I4✓ | D10✓ D11✓ B2✓ B3✓ | D12✗ | D13✗ D14✓ M6✓ B4✗ B5✓ | — | B1✗ B2✓ B3✓ B4✗ B5✓ |
| K2 | C1✓ | D2✓ D6✓ D15✓ C2✓ C3✓ C5✓ C6✓ C7✓ C8✓ | D3✓ D4✗ D5✓ D7✗ D8✗ D9✗ D10✓ C4✓ | D10✓ D11✓ A1✓ A2✓ A3✓ B3✓ | D12✗ C-T✗ | C-T✗ B4✗ | C1✓ C2✓ C3✓ C4✓ C5✓ C6✓ C7✓ C8✓ A1✓ A2✓ A3✓ | B1✗ B3✓ B4✗ |
| K3 | M1✓ | M3✓ M4✓ M5✓ I5✓ I7✗ | M2✓ M8✗ | M4✓ M5✓ B3✓ | M7✓ | M6✓ M7✓ B4✗ B5✓ | — | B1✗ B3✓ B4✗ B5✓ |
| K4 | I1✓ | I2✓ I3✗ I4✓ I5✓ I7✗ | I3✗ I4✓ | B2✓ | — | I6✓ | — | B2✓ |
| K5 | — | — | — | — | — | — | — | — |
<!-- FIN:COB-MATRIZ -->

(✓ PASS, ✗ FAIL = hallazgo.) **Huecos de la matriz, explicados:**
- **"Contrato" en K1, K3 y K4** es una decisión de diseño. El enunciado pide un *contract test* en un conector (K2). K3 y K4 unen con partes externas que el equipo no controla, así que se verifican con sustitutos y oráculos al otro lado (§8.5). K1 tiene su contrato en el DDL y lo verifica S1.
- **"Tiempo" en K4** aparece vacío porque I6 está clasificado como "falla". I6 **sí** verifica K4-08: página de error a los 5,1 s, por el `socket-timeout` de 5 s.
- **K5 completo** es riesgo residual (§3.5).

### 7.5 Detección de defectos inyectados en las interacciones

<!-- INICIO:DEFECTOS -->
| ID | Defecto | Lado | Cómo se inyecta | Tests que lo detectan (salida) | Evidencia |
|---|---|---|---|---|---|
| **X1a** | **Renombrar un campo** de la petición: `keyTransform clientId → "client_id"` pasa a `"clientId"` | Consumidor (cliente JS) | Cambio temporal en `organizations.ts`, revertido (`git diff` vacío) — E2.3 | **C5 (consumidor)**: `query client_id: expected null to be 'account'` | `../results/s2-consumidor/20261201-175759-E2.3` |
| **X1b** | **Renombrar un campo** de la respuesta esperada: `alias → slug` | Contrato (lado consumidor) | Copia mutada del contrato — E2.1 | **C1b y C4 (proveedor)**: `$[0].slug: falta (se esperaba string)`, `$.slug: falta` | `../results/s2/20261201-175510-E2.1` |
| **X2** | **Cambiar un formato**: `domains` como lista de strings en lugar de objetos `{name, verified}` | Contrato (lado consumidor) | Copia mutada del contrato — E2.4 (nuevo) | **C1b y C4 (proveedor)**: `$[0].domains[0]: tipo object, se esperaba string`. **No** lo detectan C3 ni C7: el proveedor **acepta** strings en la entrada. Tampoco el lado consumidor (el cliente pasa el cuerpo sin interpretarlo). | `../results/s2/20261201-194821-E2.4`, `../results/s2-consumidor/20261201-193518-E2.4` |
| **X3** | **Estrechar un límite en un solo lado**: `org.name` → `varchar(200)` en la BD | BD | Variable del arnés — E1.2 | **D3**: `expected <201> but was <500>` (solo D3 de los que estaban en verde) | `../results/s1/20261201-164251-E1.2`, `../results/s1/matriz-experimentos.txt` |
| **X4** | *Timeout* SMTP del realm alto (parte lenta sin defensa) | Configuración de K3 | Fixture — E3.2 | **M7**: respuesta en > 7 s. Con el runner, el diff de los 71 veredictos contra la base es solo `PASS M7 → FAIL M7`. | `../results/runner-experimento-E3.2.txt`, `../results/s3/20261201-174818-E3.2` |
| **X5** | Broker con `tokenUrl`/`jwksUrl` por la **dirección equivocada** (la pública del navegador en lugar del canal interno) | Configuración de K4 | Fixture — E4.2 | **Antes del refuerzo: ningún test de conectividad ni de interfaz lo detectó.** I1 e I2 en verde: en Docker Desktop un contenedor sí alcanza `host.docker.internal:<puerto>`. Solo I6 se puso en rojo, de forma **indirecta** (la falla de Toxiproxy quedó fuera del camino). **Después del refuerzo: I2 lo detecta** (ver abajo). | antes: `../results/s4/20261201-175306-E4.2`; después: `../results/20261201-194602/s4-E4.2` |
<!-- FIN:DEFECTOS -->

**Refuerzo de X5** (defecto no detectado → nuevo oráculo → nueva corrida):
- **Por qué no se detectaba.** Los oráculos de I1 e I2 miraban el resultado (usuario creado, membresía), no **por dónde** cruzó la interacción. Con la dirección equivocada, el resultado es el mismo: en Docker Desktop un contenedor sí alcanza `host.docker.internal:<puerto>`.
- **Refuerzo.** En `S4KeycloakIdpTest.i2` se añadió un oráculo **en el conector**: el *access log* del IdP debe mostrar que el `POST …/token` vino de la IP de Toxiproxy, es decir, del *back-channel* interno.

<!-- INICIO:REFUERZO -->
| Corrida | E4.2 activo | I2 | Mensaje |
|---|---|---|---|
| `../results/s4/20261201-175306-E4.2` (antes del refuerzo) | sí | **PASS** | — |
| `../results/20261201-193625/s4` (después, sistema intacto) | no | **PASS** | `POST token llegó al IdP desde 172.24.0.2 (Toxiproxy=172.24.0.2)` |
| `../results/20261201-194602/s4-E4.2` (después, con el defecto) | sí | **FAIL** | `K4 (dos canales): el canje del código debe cruzar el back-channel interno ==> expected: <172.24.0.2> but was: <172.24.0.1>` |
<!-- FIN:REFUERZO -->

**Análisis.**
- **Dónde se detecta cada defecto.** Los defectos de forma de K2 (X1a, X1b, X2) se detectan en el lado del contrato **donde importan**, y el mensaje nombra la interacción y la ruta JSON. X1a lo detecta el consumidor; X1b y X2, el proveedor.
- **Por qué X2 no se refuerza del lado consumidor.** `keycloak-admin-client` no transforma los cuerpos: un cambio de formato que el contrato y el cliente comparten no puede romper al cliente. Además, X2 mostró una asimetría real: el proveedor **acepta** `"domains": ["x"]` en la entrada (C3 y C7 en verde) pero **responde** objetos (O-3).
- **Límite estrechado en un solo lado (X3).** Solo lo detecta un caso **en** el límite (D3). Los casos fuera del límite ya estaban en rojo por H-1. Por eso el diseño incluye siempre el par "en el límite / fuera del límite".
- **Tiempo (X4).** Solo lo detecta un test que mide tiempo **con la parte lenta inyectada** (M7). Ningún test funcional lo habría visto.
- **X5 es la lección principal.** Un test de conectividad que mira el resultado no prueba **qué camino** tomó la interacción. Con dos canales (K4), el oráculo debe estar en el conector.

### 7.6 Cierre por sub-estructura (como la tabla final del laboratorio)

<!-- INICIO:CIERRE -->
| | S1 | S2 | S3 | S4 | Flujos B# |
|---|---|---|---|---|---|
| Conector | K1 (JDBC/JPA), con Toxiproxy | K2 (HTTP), por contrato | K3 (SMTP), con Toxiproxy | K4 (OIDC, dos canales) | K2, K3, K1, K4 |
| La otra parte | PostgreSQL real | *Stub* del contrato (consumidor) / Keycloak real (proveedor) | Mailpit (con *chaos*) | 2.º Keycloak como IdP | Todas, integradas |
| Oráculo | JDBC propio | El contrato (tipo + reglas) | Buzón + `ORG_INVITATION` | BD + página + *access log* del IdP | Buzón + BD + Admin REST + página |
| Qué mostró romperlo | Límites solo en la BD → 500 (H-1); carrera → 500 (H-2); BD sin respuesta → petición colgada (H-3); dirección fija → otra BD (E0.1) | Cambios de un lado se detectan sin el otro (X1, X2); contrato en papel con 3 errores; sin *timeout* en el consumidor (H-8) | Envío síncrono acotado; correo enviado sin invitación guardada (H-4); dos límites para la misma URL (H-5) | El emisor sigue al canal del navegador; vincular un dominio al IdP bloquea a usuarios ajenos e invitados (H-6, H-7); la dirección equivocada pasaba inadvertida (X5) | El flujo principal deja una membresía `MANAGED` no documentada (H-9); fallas en K3/K1 sin datos a medias |
| Qué **no** puede mostrar | Varias réplicas (K5); migraciones con datos; carga sostenida; otras configuraciones del pool | Si la **UI** muestra bien los datos (no se renderizan componentes); paginación con muchos datos; permisos por rol; persistencia real (lo cubre S1) | TLS/STARTTLS, autenticación SMTP, rechazos por políticas de un MTA real, colas y reintentos, entregabilidad | IdP comerciales (otros *claims*, rotación de claves), SAML, *hostname* fijo con TLS, *logout* por *back-channel*, `userinfo` | Carga, réplicas, navegadores distintos de Chromium, vencimiento real de invitaciones, aceptación de un usuario existente, membresía `MANAGED` por IdP |
<!-- FIN:CIERRE -->

---

## 8. Hallazgos

Fuentes: `evidence/s1-REQ-06.md`, `s3-REQ-07.md`, `s4-REQ-08.md`, `s2-REQ-09.md`, `flujos-REQ-10.md` y `adecuacion-REQ-12.md`. Las causas se confirmaron en los logs de **ambas** partes (`keycloak-*.log`, `idp-*.log`), como en el E4.2 del laboratorio.

### 8.1 Defectos encontrados (esperado vs. observado)

| ID | Partes y conector | Test(s) | Esperado (cláusula) | Observado (corrida de referencia) | Causa (log / código) |
|---|---|---|---|---|---|
| **H-1** | Keycloak (Admin REST) → PostgreSQL, K1 | D4, D7, D8, D9 | Exceder un límite del almacén → **400** `{errorMessage}` y 0 filas (K1-05 [Equipo]; la API declara 400 para datos inválidos) | **500** `{"error":"unknown_error"}` con `name`/`alias` de 256, `description` de 4001 y `redirectUrl` de 2049. Sin filas parciales. | `PSQLException: value too long for type character varying(255/4000/2048)`. El límite existe **solo en la BD**; ningún lado lo valida antes. |
| **H-2** | Keycloak → PostgreSQL, K1, bajo concurrencia | D12 | 10 altas simultáneas con el mismo nombre → 1 fila, un 201 y el resto **409** (K1-07 [Equipo]) | 1 fila y un 201 en cada ronda (la BD defiende la invariante), pero 8 o 9 de las 10 respuestas son **500** | `duplicate key value violates unique constraint "uk_org_name"`. El *check-then-act* (`JpaOrganizationProvider.java:121-123`) solo traduce a 409 el caso secuencial. |
| **H-3** | Keycloak → PostgreSQL, K1; la BD no responde | D13 | 5xx en ≤ 30 s (K1-12 [Equipo]) | Sin respuesta a los 35 005 ms: el cliente abandona. Al quitar la falla, el servicio vuelve en 54 ms y sin filas parciales. | `SQL_SLOW … took 35005 milliseconds`. La petición HTTP no tiene un tiempo límite de consulta. |
| **H-4** | Keycloak → SMTP (K3) y Keycloak → PostgreSQL (K1) | M8 | Nunca un correo enviado sin su invitación guardada (K3-09 [Equipo]) | 500, pero **el correo sale** con un enlace de 3536 caracteres y **0 filas** en `ORG_INVITATION`: el enlace lleva a una invitación inexistente | `value too long for type character varying(2048)` en `INVITE_LINK`, **después** del envío. El enlace lleva un JWT con la `redirectUrl` de la organización, que por sí sola admite 2048. |
| **H-5** | Keycloak → PostgreSQL (K1), entre dos tablas | M8 | Registrar la `redirectUrl` de la organización como *redirect URI* válida de `account`, como pide la documentación (`managing-organization.adoc:47`) | Registrar la URL de 2048 → **500**; solo funciona un comodín corto | `ORG.REDIRECT_URL` es `VARCHAR(2048)`, pero `REDIRECT_URIS.VALUE` es `VARCHAR(255)`: dos límites para el mismo dato |
| **H-6** | Navegador → Keycloak ↔ IdP (K4) + validador | I3 | Si el dominio no coincide, "la organización se omite" y el login termina sin membresía (K4-03, `authenticating-members.adoc:115`) | Con el dominio **vinculado al IdP**, un usuario de otro dominio **no puede** terminar el login: la revisión de perfil se fuerza (aun en `missing`) y lo rechaza | `OrganizationMemberValidator.java:103-106` valida contra los dominios del IdP sin importar si el usuario sería miembro. Con E4.1 (sin dominio), el usuario entra. |
| **H-7** | Navegador → Keycloak ↔ IdP (K4) + K3 + K1 | I7 | La invitación "se salta todo el algoritmo… sin importar el dominio" (K4-06, `authenticating-members.adoc:85-89`) | El invitado de dominio ajeno es rechazado en la revisión; 0 membresías y la invitación sigue pendiente | El mismo validador no tiene en cuenta la invitación. Con E4.1, el invitado queda `UNMANAGED` y la invitación se borra. |
| **H-8** | Admin UI / `keycloak-admin-client` → Keycloak, K2 | C-T | Si el proveedor no responde, el consumidor reporta error en ≤ 10 s (K2-16 [Equipo]) | El cliente creado **como en la Admin UI** sigue sin respuesta a los 10 000 ms: la promesa nunca se resuelve y la pantalla quedaría "cargando" | `admin-client.tsx:27-29` crea el cliente sin `timeout`, y `agent.ts:250-254` solo aborta si lo hay. **Corrección demostrada (C-T.fix)**: con `timeout: 5000` rechaza a los 5002 ms. |
| **H-9** | Navegador → Keycloak (registro) → PostgreSQL, K1 | B1, B4 | Aceptar una invitación produce una membresía `UNMANAGED` (K1-10; `managing-members.adoc:30-53,111-113`) | Un usuario **nuevo** que acepta registrándose queda **`MANAGED`**. El resto del flujo cumple: 1 correo, invitación borrada, miembro listado. | `RegistrationUserCreation.java:369` llama a `addManagedMember`. Parece intencional en el código, pero no está documentado: según la documentación, borrar la organización o el miembro **borra la cuenta**, y la misma invitación da tipos distintos según cómo se acepte. |

**Matiz.** En H-1, H-2, H-3, H-4 y H-8, la documentación no define qué debe pasar. El esperado lo fijó el equipo **antes de ejecutar** (cláusulas [Equipo]). Se reportan como defectos de la interacción porque el observado (500 genérico, petición colgada, correo sin invitación) no es aceptable para ningún contrato razonable.
H-6, H-7 y H-9 contradicen la documentación oficial. En H-9 el código parece intencional, así que se reporta como **inconsistencia entre documentación y comportamiento**.

**Lo que se confirmó que sí funciona** (hipótesis de riesgo que **no** se materializaron):
- **Sin invitación huérfana tras un fallo de envío.** La transacción hace *rollback* y el reintento funciona con las tres fallas de M6 (K3-07).
- **Envío SMTP acotado** por los *timeouts* del realm: 2038 ms (M7).
- **Una BD caída al aceptar** la invitación no deja datos a medias, y la invitación sigue utilizable (B5).
- **La regla "un dominio por organización"** la impone el código (D10), aunque el esquema no la imponga.
- **El proveedor acepta `multipart`** en `invite-user` (C5, C5b).

### 8.2 Problemas en los contratos

| # | Problema | Fuentes en conflicto | Estado tras ejecutar |
|---|---|---|---|
| PC-1 | `POST /organizations` responde 409 sin declararlo en `@APIResponses` (PUT sí lo declara) | `OrganizationsResource.java:98-102` vs `:121-122` | **Confirmado** por A2 en ambos lados |
| PC-2 | `invite-user` declara `@Consumes(x-www-form-urlencoded)` y el cliente envía `multipart/form-data` | `OrganizationMemberResource.java:133` vs `agent.ts:218-219` | **Solo de documentación**: el proveedor acepta `multipart` (C5, C5b → 204) |
| PC-3 | La documentación cita `/admin/realms/{realm}/orgs/{orgId}/invitations`, una ruta que no existe | `managing-members.adoc:183-186` vs `RealmAdminResource.java:657` | **Confirmado** por C6b (404) |
| PC-4 | Ningún lado define qué pasa al exceder 255/4000/2048, y nadie valida longitud antes de la BD | DDL vs `OrganizationsValidation.java:33-48` | Se materializó como **H-1** (y H-4/H-5) |
| PC-5 | "Un dominio no se comparte" está documentado, pero el esquema no lo impone | `managing-organization.adoc:50` vs `jpa-changelog-25.0.0.xml:121-133` | El código lo impone en secuencia (D10 PASS). Bajo concurrencia no se probó: riesgo abierto, análogo a H-2. |
| PC-6 | Ningún lado de K2 define un límite de tiempo | `admin-client.tsx:27-29`, `agent.ts:250-254` | Se materializó como **H-8** |
| PC-7 | Los *timeouts* SMTP solo están en el código; `realms/email.adoc` no los menciona | `DefaultEmailSenderProvider.java:158-160` | El comportamiento coincide con el código (M7 PASS, E3.2); falta documentarlo |
| PC-8 | En K4, el emisor (`iss`) depende del canal por el que se autenticó el usuario, y `userinfo` rechaza tokens pedidos por otro host | Spike `results/s4-spike/spike-canales.md` | Configuración fijada: `authorizationUrl`/`issuer` públicos, `token`/`jwks` internos y `userinfo` desactivado |

**Observaciones** (no contradicen un contrato, pero afectan la verificación):
- **O-1.** El *access log* de Keycloak registró `200` para la petición de D13, que **nunca respondió** al cliente. El *access log* no es un oráculo fiable para peticiones abortadas.
- **O-2.** Los 500 inesperados llevan `{error, error_description}` y no `{errorMessage}`: la forma de error de K2 no es única. El consumidor JS lee los dos campos.
- **O-3.** El proveedor acepta `domains` como lista de strings en la entrada, pero siempre responde objetos `{name, verified}`. La documentación no menciona esta asimetría.

**El contrato escrito en papel tenía 3 errores** que solo la ejecución mostró:
1. El cliente emite `/organizations/` con barra final.
2. Ante un 404, el cliente devuelve `null`, no `undefined`.
3. `description` se omite si es nula.

Se corrigieron el contrato y la cláusula K2-03, sin tocar los esperados que sí venían del contrato publicado.

### 8.3 Interacciones difíciles de verificar, y por qué

| Interacción | Dificultad | Cómo se resolvió (o qué queda) |
|---|---|---|
| **K4 tiene dos canales** (navegador y *back-channel*) con *hostname* dinámico | Desde el navegador, el IdP solo se alcanza por el puerto mapeado; desde Keycloak, por el alias interno. El emisor del token sigue al canal del navegador. | Spike de 4 corridas; separación de canales configurada (PC-8). E4.2 mostró que la red **no** impone la separación: hizo falta un oráculo en el conector (X5). |
| **Inyectar "IdP caído" en el momento exacto** (I6) | Playwright no intercepta peticiones que llegan por una redirección 302, así que pausar el contenedor desde `page.route` nunca inyectó la falla | Toxiproxy delante del *back-channel* (`toxiproxy:8668 → idp:8080`), con un *toxic* `timeout` activado justo antes de enviar las credenciales |
| **El framework de tests oficial de Keycloak** | Usa puertos fijos (`localhost:8080`, GreenMail en `localhost:3025`) y el "IdP externo" es otro realm **del mismo proceso** | Se descartó (decisión D-2). Arnés propio con Testcontainers, puertos aleatorios y el IdP en un 2.º contenedor. |
| **Carrera de duplicados** (D12) | Una carrera no se reproduce en cada corrida si se lanza "a ojo" | Barrera de 10 hilos y 5 rondas. La carrera se forzó en todas las corridas (1 fila y 500 en cada ronda). |
| **Reglas decididas antes de cruzar el conector** (D6, M5, B3) | Ningún cambio en la otra parte las pone en rojo por su aserción principal | Solo se vieron fallar por el oráculo (E0.1). Queda declarado como limitación (§6.6). |
| **K5: réplicas de Keycloak** | Exige un clúster JGroups dentro de Testcontainers: costoso e inestable | Riesgo residual (§3.5): una caché de organizaciones obsoleta en otra réplica no se detectaría |
| **Invitación vencida** | Exige manipular el reloj del servidor o esperar el vencimiento | No cubierta (§7.4) |
| **Plan B en AWS** | Previsto por si el build local fallaba | No hizo falta: el build y las suites corren localmente |

### 8.4 Respuestas a las preguntas del laboratorio que aplican a Keycloak

**¿Qué copia del límite de longitud debería ser la fuente de verdad?**
En Keycloak hay **una sola** copia, la del DDL (`VARCHAR(255)`), y por eso un exceso sale como 500 (H-1).
El laboratorio mostró el riesgo contrario: con dos copias, se desalinean (E1.2 aquí lo reproduce estrechando un solo lado).
La fuente de verdad debería ser **el contrato publicado de la API**: la longitud máxima declarada en la representación y validada en el recurso, que responde 400. El DDL debería derivarse de ella y quedar como **última defensa**.
Con una sola definición (por ejemplo, la longitud de la columna JPA reutilizada por el validador) ambas no pueden desalinearse.

**¿Qué carrera no puede reproducir la prueba?**
D12 no usa un doble: lanza peticiones HTTP concurrentes reales contra Keycloak y PostgreSQL reales, así que la carrera *check-then-act* ocurre de verdad.
No puede reproducir la carrera **entre réplicas** de Keycloak con cachés distintas (K5), ni la de dominios duplicados bajo concurrencia (PC-5).

**¿Por qué K2 se verifica con un contrato y K3/K4 con sustitutos?**
K2 une dos componentes **del mismo sistema** que evolucionan por separado, en TypeScript y Java. El contrato compartido permite verificar cada lado **sin el otro** y saber **quién** rompió la interfaz: E2.1 lo atribuye al proveedor y E2.3 al consumidor.
K3 y K4 unen Keycloak con **partes externas** que el equipo no controla ni versiona: no hay "otro lado" donde correr un test de contrato. Se sustituyen por algo que reproduce su interfaz publicada, incluidas sus fallas (Mailpit con *chaos*, un 2.º Keycloak, Toxiproxy), y se observa al otro lado.
**¿Cómo verificar el sustituto contra el real?** Cada suposición está escrita en §3.4. Habría que repetir M1/M2 e I1/I2 contra el SMTP y el IdP reales de la organización al cambiar de proveedor o de versión, por ejemplo en un ambiente de *staging*.

**¿Qué componente debería convertir una caída de la BD en un error legible, y con qué código?**
Keycloak, en la Admin REST, con **503** `{errorMessage}` y dentro de un tiempo acotado.
D14 muestra que hoy, ante una conexión cortada, responde 500 genérico en milisegundos. D13 muestra que, ante una BD que no responde, **no responde mientras dure la falla** (35 s sin respuesta, H-3).
Una interacción que lo forzaría en el contrato K2: *"dado que la BD no está disponible, `POST /organizations` → 503 `{errorMessage: string}` en ≤ 30 s"*. Hoy fallaría en el proveedor.

**¿Qué diferencia hay entre inyectar una falla en el conector y detener la parte real?**
Se hicieron las dos cosas. D14[reset_peer] y M6[conexion_cortada] cortan la conexión **en el conector** con Toxiproxy. D14[bd_caida], M6[no_esta] y M6[rechaza] simulan la **parte** ausente o que rechaza. D13, M7 e I6 simulan la parte que **no responde**.
Los resultados difieren: una conexión cortada da 500 en milisegundos; una parte que no responde depende de si existe un *timeout* (sí en SMTP e IdP; **no** en la BD, H-3).
E1.7 mostró además que una falla inyectada solo existe si el inyector está **en el camino**.

**¿Por qué B1 y B2 no son pruebas de sistema?**
1. **El objeto es la interacción, no la interfaz externa.** El oráculo de B1 no es "el usuario ve su cuenta", sino lo que quedó al otro lado de cada conector: exactamente 1 correo en el buzón (K3), la invitación borrada y la membresía con su tipo en `USER_GROUP_MEMBERSHIP` (K1), y el miembro listado por la Admin REST (K2). Por eso B1 detectó H-9, que la pantalla no muestra.
2. **Las partes externas están sustituidas**: el SMTP por Mailpit y el IdP por un 2.º Keycloak. Las fallas se inyectan en los conectores.
3. **El entorno es efímero**, lo crea el test y tiene estado controlado por realm. No es un despliegue real con datos, TLS y *hostname* fijo.

### 8.5 Conclusión

- **Cuatro conectores verificados**, con 47 casos y 71 veredictos (59 PASS, 12 FAIL, 0 ERROR).
- **Nueve defectos de interacción.** Todos aparecen en la costura entre dos componentes: el límite que solo existe en la BD (H-1), las violaciones de la BD que llegan como 500 (H-2), la petición que no tiene tiempo límite (H-3, H-8), el correo enviado antes de un *commit* que falla (H-4), el mismo dato con dos límites en dos tablas (H-5), y reglas de dominio y de membresía que contradicen la documentación (H-6, H-7, H-9).
- **Lección de adecuación.** El oráculo debe estar **en el conector o al otro lado**: eso hizo visibles H-1, H-4 y H-9, y el refuerzo de I2 (X5) mostró que, con dos canales, ni siquiera el resultado correcto prueba que la interacción tomó el camino correcto.
