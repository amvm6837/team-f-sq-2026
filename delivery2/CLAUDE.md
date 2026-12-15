# CLAUDE.md — Delivery 2 (Verificación a nivel de integración) · Equipo F · Software Quality 2026-II

## Contexto
- Curso: Software Quality (SQ_2026ii), prof. Jeisson Andrés Vergara Vargas. **Entrega: viernes 4-dic-2026, antes de 23:59**, PDF `team-F-p2` por Classroom (una sola persona sube).
- Referencias obligatorias (leerlas antes de tocar nada):
  - `docs/[SQ_2026ii] - Laboratory 2.pdf` — el **modelo a imitar**: sub-estructura → conector (K#) → contrato del conector → tests con oráculo *al otro lado del conector* → "romper a propósito" (E#.#) → tabla de cierre (qué mostró / qué no puede mostrar).
  - `docs/[SQ_2026ii] - Project Delivery 2.pdf` — requisitos 3.1–3.5 y documento de 8 secciones.
- Sistema bajo prueba: Keycloak (`../keycloak`, `999.0.0-SNAPSHOT`, sin `.git`; = `main@d22c7c58`, ver `../delivery1/results/version-bajo-prueba.md`). **Ver decisión D-1**: la imagen que corra en los contenedores define la versión bajo prueba de esta entrega.
- Feature bajo prueba: **Organizations** (la misma de la entrega 1), ahora mirando sus interacciones con BD, correo, IdP externo y cliente JS.
- **La entrega 1 sigue en curso** (pasos 5–9 de `../delivery1/CLAUDE.md`). Prioridad: no romperla.

## Reglas para trabajar en esta carpeta
1. **No tocar `../delivery1/`.** Si algo de D1 sirve (scripts, imágenes fijadas, runner), se copia/adapta aquí. Todo archivo que D2 añada dentro de `../keycloak` va en archivos/rutas nuevas que ninguna suite de D1 ejecute; nunca editar código de producción salvo en un experimento E#.# que se revierte en el mismo paso y queda registrado.
2. **Nada se reporta sin haberse ejecutado** (igual que D1). Cobertura de interacción, defectos detectados y veredictos salen de corridas reales guardadas en `results/`. Lo que aquí figura como "candidato" o "hipótesis" **no es un hallazgo** hasta que un test lo muestre.
3. **Dentro de la sub-estructura todo es real**; solo se sustituye lo que queda fuera (PDF §2). Ningún mock de Keycloak, de PostgreSQL ni del conector bajo prueba. Cada sustituto (p. ej. Mailpit como "servidor SMTP de la organización", un 2.º Keycloak como "IdP corporativo") se declara con la suposición que hace sobre el sistema real.
4. **Entorno efímero creado por los tests** (Testcontainers): red propia, puertos aleatorios, nada de `localhost:8080`/`5432`/`3025` escritos a mano (PDF §3.4, lab E1.1). Sin `docker-compose up` previo para las dependencias.
5. **Oráculo al otro lado del conector** (o en el conector), no solo la respuesta del llamador: BD → conexión JDBC propia del test, independiente de Keycloak; SMTP → API del buzón; IdP → estado en ambos realms/servidores; contrato → archivo de contrato compartido.
6. **Cada test puede fallar**: por cada sub-estructura, al menos un experimento "romper a propósito" (E#.#) que ponga el test en rojo, documentado con la salida.
7. **Aislamiento entre tests explicado**: realm nuevo por test/clase (o limpieza explícita antes y después) + buzón vaciado + filas verificadas por ID. `ROLLBACK` no sirve: Keycloak y el oráculo usan conexiones distintas con commit (lab §3.3).
8. **IDs**: cada test lleva el ID de su caso en el nombre/`@DisplayName`/título, y coincide con la tabla de diseño. Esquema propuesto (calcado del lab): `D#` BD (S1), `M#` correo (S3), `I#` IdP (S4), `A#` API proveedor y `C#` contrato (S2), `B#` flujos de negocio, `E#.#` experimentos, `X#` defectos de adecuación (§3.5).
9. **Diseño antes que código**: los casos se derivan de los contratos y se registran en la tabla (ID, sub-estructura, conector, aspecto, técnica, entradas, resultado esperado) *antes* de implementarlos (PDF §3.3).
10. **Contratos con fuente por cláusula** (doc oficial `keycloak/docs/documentation/server_admin/...`, anotaciones `@APIResponse` publicadas como API REST, comentario, código). Lo que sale solo del código: **[Suposición]**.
11. **Un comando por suite** que crea el entorno, corre y da veredicto por test, con exit code real (heredar reglas del runner de D1: sin `|| true`, sin `echo` como sustituto).
12. Idioma del documento: español (`evidence/team-F-p2-es.md` como fuente).

## Validación de los caminos propuestos (hecha contra el código, 30-nov)

| # | Propuesta | Veredicto | Evidencia / ajuste |
|---|---|---|---|
| S1 | Keycloak ↔ PostgreSQL (JDBC/JPA), límites 255/256 | ✅ Válido, **reforzado** | `ORG.NAME`, `ORG.ALIAS`, `ORG_DOMAIN.NAME` son `VARCHAR(255)` (changelogs 25.0.0/26.0.0); `DESCRIPTION` 4000; `REDIRECT_URL` 2048. **No hay validación de longitud** en `OrganizationsResource.create` ni en `JpaOrganizationProvider.create` (solo nombre en blanco, alias, duplicados) → el límite solo lo impone la BD: es exactamente el E1.2 del lab ("dos copias del límite"; aquí solo hay una). Resultado esperado de 256 caracteres: decidirlo **desde el contrato** (400), no desde el código. |
| S1+ | (añadido) Carrera en nombre duplicado | ➕ Nuevo | `JpaOrganizationProvider.create` hace *check-then-act* (`getByName` → 409) y la única defensa ante concurrencia es `UK_ORG_NAME`. Análogo al D8 del lab (el trigger como única defensa). Oráculo: exactamente 1 fila en `ORG` y respuestas ∈ {201, 409}. |
| S2 | Admin UI / `keycloak-admin-client` ↔ REST, contract test ambos lados | ✅ Válido, **sin Pact** | Consumidor real: `js/libs/keycloak-admin-client/src/resources/organizations.ts` (rutas, métodos, `invite-user` como `FormData` con `client_id`). Pact no está en el repo; se hace a mano como el lab (`contracts/organizations-api.json`, comparación por tipo + reglas). Lado consumidor en `js/apps/admin-ui` (vitest, ya montado en D1); lado proveedor = replay contra el Keycloak del contenedor. |
| S2+ | (añadido) Timeout en el consumidor | ➕ Nuevo | `KeycloakAdminClient` solo pone `AbortSignal.timeout` si se configura `timeout` (`client.ts:130`, `agent.ts:252`) y la Admin UI lo crea **sin** timeout (`apps/admin-ui/src/admin-client.tsx:27`). Es el E4.1/B5 del lab trasladado: **hipótesis** de que una pantalla se queda en "cargando" si Keycloak no responde. Verificar antes de reportar. |
| S3 | Keycloak ↔ SMTP (GreenMail/Mailpit) por invitación | ✅ Válido | `OrganizationInvitationResource.sendInvitation`: crea fila `ORG_INVITATION` → construye link → envía correo **síncrono** → si `EmailException`: 500 `"Failed to send invite email"`. Timeouts SMTP: 10 s por defecto, configurables por realm (`DefaultEmailSenderProvider:158-160`: `timeout`, `connectionTimeout`, `writeTimeout`). Cláusulas de error y tiempo con fuente directa. |
| S3+ | (añadido) Orden "persistir vs. enviar" | ➕ Nuevo | La fila se crea antes del envío y el commit ocurre después. Casos a diseñar: (a) SMTP caído → ¿queda fila `ORG_INVITATION` huérfana? (si queda, el reintento da 409 "pending invitation"); (b) `INVITE_LINK VARCHAR(2048)` contiene un JWT con `redirectUri`, y `ORG.REDIRECT_URL` admite 2048 → posible link > 2048 → ¿falla el commit **después** de enviado el correo? Ambos son hipótesis cruzando K1+K3. |
| S4 | Keycloak ↔ IdP externo (OIDC), donde actúa el validador | ⚠️ Válido **con matices** | El validador solo rechaza en contexto `IDP_REVIEW` (pantalla *review profile* del first-broker-login) y si el IdP está vinculado a la org con dominios (`OrganizationMemberValidator.java:63-69,102-106`). Pero la doc (`organizations/authenticating-members.adoc`, "Step 4") dice que si el dominio no coincide **la organización se omite**: el login puede terminar bien **sin** membresía. Hay **dos comportamientos según configuración** → el flujo de error debe fijar la configuración (review profile ON, IdP con dominio, auto-membership) y su oráculo es: mensaje "Email domain does not match…" + 0 filas en `USER_GROUP_MEMBERSHIP` para el grupo interno de la org + (según variante) usuario no creado. Además: membresía por dominio exige **email verificado** → puede intervenir SMTP. |
| S5 | Keycloak ↔ Keycloak (Infinispan) | ✅ Como riesgo residual | Existe soporte (`test-framework/clustering`, `OrganizationCacheTest` upstream) pero el costo es alto; se lista como riesgo residual con justificación. |
| Flujo principal | Invitar miembro: REST → Keycloak → SMTP → aceptación → fila en PostgreSQL | ✅ Válido | Usuario nuevo: link de **registro** con token; usuario existente: action token → `InviteOrgActionTokenHandler:172-175` hace `addMember` y **borra** la invitación. Oráculo en BD: fila en `USER_GROUP_MEMBERSHIP` (`GROUP_ID = ORG.GROUP_ID`, `MEMBERSHIP_TYPE='UNMANAGED'`) y 0 filas en `ORG_INVITATION` para ese id. Requiere un *driver* de navegador (seguir el link y enviar el formulario). |
| Flujo de error | Broker con correo de dominio ajeno → rechazo → sin membresía | ⚠️ Válido con la configuración fijada (ver S4) | Variante alternativa (más barata, sin IdP): aceptar una invitación vencida/revocada → página "stale link" y 0 filas de membresía. |

### Hallazgos de la validación que condicionan el diseño
- **Keycloak ya trae pruebas de integración de Organizations** (`keycloak/tests/base/src/test/java/org/keycloak/tests/organization/**`, p. ej. `OrganizationSharedIdpBrokerTest`, `OrganizationInvitationTokenTest`). Sirven como referencia de *cómo* montar fixtures (realm proveedor + realm consumidor, `@InjectMailServer`), **no** se copian: nuestros casos salen de nuestros contratos y se citan si se toma una idea.
- **El framework de tests de Keycloak usa puertos fijos** (servidor en `localhost:8080` — `EmbeddedKeycloakServer:51`, `DistributionKeycloakServer:238`; GreenMail en `localhost:3025` — `GreenMailSupplier:14`). Choca con la regla "sin puertos codificados" (§3.4). Ver D-2.
- En `tests/base`, el "IdP externo" es **otro realm del mismo servidor**: cruza el conector OIDC por HTTP pero es el mismo proceso. Para que S4 sea "dos componentes" sin discusión, el IdP debería ser un 2.º contenedor.

## Estructura propuesta (sección 3 del documento)

| Conector | Desde → Hacia | Tipo | Interfaz |
|---|---|---|---|
| K1 | Keycloak → PostgreSQL | Conector de BD (JDBC/JPA + Liquibase), síncrono | Tablas `ORG`, `ORG_DOMAIN`, `ORG_INVITATION`, `USER_GROUP_MEMBERSHIP`, `KEYCLOAK_GROUP` y sus restricciones |
| K2 | Admin UI / `keycloak-admin-client` → Keycloak | HTTP/JSON (y `multipart/form-data` en invitaciones), síncrono | `/admin/realms/{realm}/organizations[/{id}[/members[/invite-user\|invite-existing-user]\|/invitations]]` |
| K3 | Keycloak → servidor SMTP | SMTP, síncrono, parte externa | Correo de invitación (`org-invite` FreeMarker) con link de registro/action token |
| K4 | Keycloak (broker) ↔ IdP externo | OIDC: front-channel (redirect del navegador) + back-channel (token/JWKS) | `/auth`, `/token`, `/certs` del IdP; claims `email`, `email_verified` |
| K5 | Keycloak ↔ Keycloak | Infinispan/JGroups | Caché de organizaciones — **residual** |
| (driver) | Navegador → Keycloak | HTTP/HTML | Páginas de login, registro, review profile, link de invitación |

| Paso | Sub-estructura | Conectores | Creado por el test | Driver |
|---|---|---|---|---|
| 1 | S1: Keycloak + PostgreSQL | K1 | Red, PostgreSQL, Keycloak | Cliente HTTP admin (Java) + JDBC oráculo |
| 2 | S3: Keycloak + PostgreSQL + SMTP | K3 (+K1) | + Mailpit/GreenMail (+ Toxiproxy para fallas) | Cliente HTTP admin |
| 3 | S4: Keycloak + IdP externo | K4 (+K1, +K3 si hay verificación de email) | + 2.º Keycloak como IdP | Navegador (HtmlUnit/Playwright) |
| 4 | S2: Admin UI/admin-client ↔ Keycloak, por contrato | K2 | Keycloak (lado proveedor) | vitest (consumidor) / JUnit (proveedor) |
| 5 | Flujos B#: invitación completa y error de broker | K2, K1, K3, (K4) | todo lo anterior | admin-client + navegador |

Estrategia: **bottom-up** como el lab (la BD primero, luego partes externas, luego el cliente, luego flujos).

## Candidatos de casos (a convertir en la tabla de diseño, no son resultados)
- Conectividad por conector: D1 (Keycloak arrancó y migró el esquema en la BD del contenedor: existen `ORG`/`ORG_INVITATION`), M1 (correo llega al buzón), I1 (descubrimiento OIDC del IdP desde Keycloak), A1/C1 (GET lista vacía).
- Interfaz y datos / valores límite: nombre/alias/dominio de 255 vs 256 por K2→K1; `description` 4000/4001; `redirectUrl` 2048/2049; nombre no-ASCII ida y vuelta (`Organización Ñandú ✓`); dominio en mayúsculas; email del invitado normalizado a minúsculas (`email.trim().toLowerCase()`) visible en `ORG_INVITATION.EMAIL` y en el destinatario del correo.
- Contrato (ambos lados) en K2: list/get/create/update de organizaciones e `invite-user` (incluye códigos 201/204/400/404/409 con forma de `{errorMessage}`).
- Inyección de fallas (≥3; candidatas): F1 PostgreSQL detenido → respuesta de la API y lo que ve la UI; F2 SMTP rechaza/caído → 500 + estado de `ORG_INVITATION`; F3 SMTP no responde (Toxiproxy `latency`/`timeout`) → Keycloak cede en ≤ timeout del realm; F4 IdP caído durante el back-channel → página de error y 0 usuarios/membresías; F5 Keycloak no responde → consumidor JS sin timeout; F6 conexión a BD cortada a mitad (Toxiproxy `reset_peer`).
- Defectos para adecuación (§3.5, ≥3): renombrar un campo en la representación (p. ej. `alias`→`slug`) en el contrato o en el cliente; cambiar formato (domains como string en vez de objeto); estrechar un límite en un solo lado (`ORG.NAME` a `VARCHAR(200)` en el changelog con la API intacta); quitar `client_id`→ cambiar `keyTransform` del cliente.

## Decisiones pendientes (resolver antes de implementar)
- **D-1 Imagen de Keycloak en contenedor.** (a) Construir imagen desde la copia local (`quarkus/dist` → `quarkus/container/Dockerfile`): conserva la versión de D1 pero exige build completo (incluye JS; el build parcial de D1 ya tomó 12m42s solo hasta `services`). (b) Imagen oficial `quay.io/keycloak/keycloak:26.8.0` (ya usada en D1 para el esquema): versión bajo prueba = tag `26.8.0`; exige documentar el diff de `organization/**` y changelogs entre 26.8.0 y la copia local. Recomendación: medir (a) con un spike acotado; si pasa de ~1 h, ir por (b). **Se decide hacer un despliegue local en primera instancia, sí no funciona, probaremos en AWS directamente para no dejar puertos fijos y evitar perder puntos en la entrega**
- **D-2 Arnés.** (a) Proyecto propio `delivery2/it` (Maven + Testcontainers + JDBC + `keycloak-admin-client` Java + jsoup/HtmlUnit), estilo laboratorio, puertos aleatorios. (b) Framework oficial `@KeycloakIntegrationTest` en un módulo nuevo: más rápido de escribir, pero puertos fijos (8080/3025), IdP en el mismo proceso y difícil inyectar fallas en conectores. Recomendación: (a). **Decidimos tomar el camino (a): proyecto propio + puertos aleatorios**
- **D-3 Dónde corre Maven con Testcontainers.** Dentro del contenedor `maven` de D1 hace falta montar `/var/run/docker.sock` y `TESTCONTAINERS_HOST_OVERRIDE=host.docker.internal` (Docker Desktop/WSL2); alternativa: JDK en Windows. Verificar con un smoke test antes de escribir casos. **Decidimos irnos con la opción 1 para dejar todo dentro del contenedor maven de D1**
- **D-4 SMTP sustituto.** Mailpit (API REST para el oráculo; verificar si su modo *chaos* sirve para F2) vs GreenMail en contenedor. Para "no responde" y "conexión cortada": Toxiproxy (módulo de Testcontainers) delante de SMTP y de PostgreSQL. **Decidimos irnos directamente con Mailpit**
- **D-5 Driver de navegador** para aceptar invitaciones y el broker: HtmlUnit/jsoup en Java (todo en una suite) vs Playwright (ya en `admin-ui`). **Decidimos probar con Playwright**

## Plan (orden)
Especificación detallada de cada paso en `requirements/` (ver `requirements/README.md`; decisiones D-1…D-5 ya tomadas).
- [x] 0. Resolver D-1…D-5 con spikes de ≤1 h cada uno; guardar evidencia en `results/spikes/`. *(Hecho 2026-11-30 vía REQ-00 y REQ-01; la evidencia quedó en `results/req-00/`, `results/req-01/`, `results/smoke-*.txt` e `results/imagen-keycloak.txt`, no en `results/spikes/`. Pendiente de D-4: probar el modo* chaos *de Mailpit para F2 en REQ-05/REQ-07.)*
- [x] 1. Estructura: diagrama de componentes y conectores + tabla K1–K5 + selección S1–S4 justificada por riesgo + residuales (S5, LDAP/federación, SAML, eventos de admin). *(Hecho 2026-12-01, REQ-02: `evidence/estructura-REQ-02.md`.)*
- [x] 2. Contratos K1–K4 (operaciones, formatos, errores, tiempos) con fuente por cláusula; **[Suposición]** donde aplique. *(Hecho 2026-12-01, REQ-03: `evidence/contratos-REQ-03.md`; 46 cláusulas, problemas de contrato PC-1…PC-7.)*
- [x] 3. Tabla de diseño de casos (ID, sub-estructura, conector, aspecto, técnica, entradas, esperado) derivada de los contratos. *(Hecho 2026-12-01, REQ-04: `evidence/diseno-casos-REQ-04.md`; 46 casos, 27 P1.)*
- [x] 4. Entorno efímero: fixtures de red, PostgreSQL, Keycloak, SMTP, Toxiproxy, IdP; oráculo JDBC; aislamiento por realm. *(Hecho 2026-12-01, REQ-05: `evidence/arnes-REQ-05.md`.)*
- [x] 5. S1 (+ E1.x). 6. S3 (+ E3.x). 7. S4 (+ E4.x). 8. S2 contrato consumidor/proveedor (+ E2.x). *(Hecho 2026-12-01: S1 REQ-06 `evidence/s1-REQ-06.md`; S3 REQ-07 `evidence/s3-REQ-07.md`; S4 REQ-08 `evidence/s4-REQ-08.md`; S2 REQ-09 `evidence/s2-REQ-09.md`. Hallazgos H-1…H-8.)*
- [x] 9. Flujos B# (principal + error), con fallas en conector y en parte. *(Hecho 2026-12-01, REQ-10: `evidence/flujos-REQ-10.md`; B1–B5, hallazgo H-9.)*
- [x] 10. Un comando por suite con veredicto por test; salidas en `results/`. *(Hecho 2026-12-01, REQ-11: `run-tests.ps1`, `evidence/runner-REQ-11.md`, `results/runner-final.txt`.)*
- [x] 11. Adecuación: matriz de cobertura de interacción (conector × operación × flujo, qué queda sin cubrir) + ≥3 defectos inyectados, qué tests los detectan, refuerzo de los no detectados. *(Hecho 2026-12-01, REQ-12: `evidence/adecuacion-REQ-12.md`, `results/cobertura-final.md`; X1–X5, refuerzo de I2.)*
- [x] 12. `evidence/team-F-p2-es.md` (8 secciones del PDF) → PDF `team-F-p2`. *(Hecho 2026-12-03, REQ-13: `scripts/documento.py` + `scripts/generar-pdf.py`; pendiente completar los nombres de §1.)*
