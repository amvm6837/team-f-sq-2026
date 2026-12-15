# REQ-08 — S4: Keycloak ↔ IdP externo por OIDC (K4)

Equipo F · 2026-12-01 · Alimenta las **secciones 6 y 8** del documento `team-F-p2` (REQ-13).
Casos: I1–I7 de `diseno-casos-REQ-04.md`. Contrato: `contratos-REQ-03.md` §5 (K4-##).
Código: `../it/src/test/java/team/f/it/s4/S4KeycloakIdpTest.java`. Comando: `bash scripts/suite.sh s4`.
Todo sale de `../results/s4/` y `../results/s4-spike/`.

## 1. Configuración fijada (y declarada)

| Lado | Configuración |
|---|---|
| **IdP** (contenedor `idp`: 2.º Keycloak, misma imagen, `start-dev`) | Realm `corp`; cliente OIDC confidencial `corp-broker` (`client_secret_post`, `redirectUris=["*"]`); un usuario por caso con `email_verified` controlado |
| **Consumidor** (realm nuevo por test) | IdP `corp` (`trustEmail=true`, `hideOnLogin=false`, *first broker login* por defecto). Organización `acme` con el dominio `acme.test` **vinculado al IdP `corp`** (`domains[].identityProviderAlias`). Vínculo IdP–organización con `autoMembership=true` y `membershipType=UNMANAGED`. *Review profile* en `on` (I2, I4) o `missing` (I3, I5, I6, I7). SMTP hacia Mailpit (verificación de email, invitaciones). Cliente público `app` que inicia el login con `kc_idp_hint=corp`. |
| **Canales** (spike, [`../results/s4-spike/spike-canales.md`](../results/s4-spike/spike-canales.md)) | `authorizationUrl` e `issuer` = URL **mapeada** (la del navegador). `tokenUrl` y `jwksUrl` = **alias interno** a través de Toxiproxy (`toxiproxy:8668 → idp:8080`). `userinfo` desactivado. Ningún puerto escrito a mano. |

**Spike** (criterio 1): se necesitaron 4 corridas. El IdP fija `iss` con la URL **del canal donde el usuario se autenticó**, y `userinfo` rechaza los tokens que se le piden por otro host. Detalle y evidencia en el archivo del spike.

## 2. Resultado con el sistema intacto

Corridas `../results/s4/20261201-173001/` y `../results/s4/20261201-174157/`, con veredictos **idénticos**: **5 PASS y 2 FAIL**, 0 contenedores residuales, unos 2 min por corrida.
La corrida `20261201-172655` no cuenta: usaba la versión de I6 que pausaba el contenedor (ver §5).

| ID | Veredicto | Observado (`s4-observado.txt`, capturas `I#-*.png`) |
|---|---|---|
| I1 | PASS | `import-config` (Keycloak lee el descubrimiento **por el *back-channel***) → 200 con `tokenUrl` interno; el navegador aterriza en el `authorization_endpoint` del host del IdP |
| I2 | PASS | Se muestra *review profile* (modo `on`), se envía sin cambios, se vuelve a la app con `code`. JDBC: usuario creado, `federated_identity` = 1, 1 membresía `UNMANAGED`. |
| **I3** | **FAIL → H-6** | `bob@otra.test` con *review profile* en `missing`: Keycloak **igual muestra** la revisión y, al enviarla, **rechaza** con "Email domain does not match any domain from the organization". El login no termina y no se crea usuario. |
| I4 | PASS | Cambiar el email a `ana2@otra.test` en la revisión → mensaje de dominio; 0 usuarios y 0 membresías (`I4-error-dominio.png`) |
| I5 | PASS | `email_verified=false` → página "Email verification"; 1 correo de verificación en Mailpit (K3); 0 membresías antes del enlace y 1 `UNMANAGED` después |
| I6 | PASS | *Back-channel* del IdP sin respuesta (Toxiproxy `timeout`) → página de error **del consumidor en 5,14 s**; 0 usuarios y 0 membresías (`I6-idp-sin-respuesta.png`). Cumple K4-07 y K4-08 (`socket-timeout` de 5 s). |
| **I7** | **FAIL → H-7** | `dan@otra.test` **invitado** abre el enlace → "Back to Login" → IdP `corp` → la revisión de perfil **rechaza** su dominio. La invitación **no** prevalece: 0 membresías y la invitación sigue pendiente. |

## 3. Hallazgos

| ID | Partes y conectores | Esperado (cláusula y fuente) | Observado | Causa |
|---|---|---|---|---|
| **H-6** | Navegador → Keycloak ↔ IdP (K4) + validador de perfil | Si el dominio del email no coincide, "la organización se omite": el login termina sin membresía (K4-03; `authenticating-members.adoc:115`) | Con el dominio de la organización **vinculado al IdP**, un usuario de otro dominio **no puede completar** el login por ese IdP: la revisión se fuerza (aun en `missing`) y lo rechaza | `OrganizationMemberValidator.java:103-106` valida en `IDP_REVIEW` contra los dominios vinculados al IdP, sin importar si el usuario sería miembro. **E4.1** (organización sin dominio): bob entra y el test cambia de comportamiento. La doc es contradictoria (`managing-organization.adoc:50` insinúa la validación). |
| **H-7** | Navegador → Keycloak ↔ IdP (K4) + K3 (invitación) + K1 | La invitación "se salta todo el algoritmo… sin importar el dominio" (K4-06; `authenticating-members.adoc:85-89,144-147`; `managing-members.adoc:111-116`) | El invitado de dominio ajeno es rechazado en la revisión de perfil; la invitación queda pendiente | El mismo validador no tiene en cuenta la invitación. Con **E4.1**, dan queda como miembro `UNMANAGED` y la invitación se borra: el bloqueo viene del vínculo dominio→IdP. |

**Problema de contrato** (para REQ-13 §8; spike): en K4 el **emisor depende del canal** (front o back), y `userinfo` solo acepta tokens pedidos por el host del emisor. Es una interacción difícil de verificar con *hostname* dinámico, no un defecto.

## 4. Experimentos (matriz: [`../results/s4/matriz-experimentos.txt`](../results/s4/matriz-experimentos.txt))

| Exp. | Qué se rompe | Previsto | Observado | Carpeta |
|---|---|---|---|---|
| **E4.1** | Organización **sin** dominio | I4 en rojo (el validador deja de rechazar) | **I4 en rojo**: el usuario con dominio ajeno entra. También I5 en rojo: sin dominio no hay compuerta de dominio y la membresía aparece **sin** verificar el email. I3 e I7 cambian de motivo: ahora bob y dan **sí** entran y son miembros (confirma la causa de H-6 y H-7). | `20261201-175108-E4.1` |
| **E4.2** | `tokenUrl`/`jwksUrl` por la URL **mapeada** (canal del navegador) en lugar del alias | I1/I2 en rojo (falla de conectividad) | **No** hay falla de conectividad: en Docker Desktop un contenedor **sí** alcanza `host.docker.internal:<puerto>`. El *back-channel* funciona por los dos caminos. Lo que se pone en rojo es **I6**: la falla de Toxiproxy queda fuera del camino (igual que E1.7). Lección: la separación de canales no la impone la red, sino la configuración. | `20261201-175306-E4.2` |
| **E4.3** | Diagnóstico con los logs de ambos contenedores (lab E4.2) | — | Así se resolvió el spike y se explicaron H-6/H-7. `keycloak-compartido.log`: `Wrong issuer from token` (spike 2), `Failed to invoke url …/userinfo` (spike 3). `idp-compartido.log`: `USER_INFO_REQUEST_ERROR … Invalid token issuer`. En I6, el log del consumidor muestra `Failed to make identity provider oauth callback: java.net.SocketTimeoutException: Read timed out` y el evento `IDENTITY_PROVIDER_LOGIN_ERROR` (`results/s4/20261201-174157/keycloak-compartido.log:221,262`). | `../results/s4-spike/*`, `results/s4/*/keycloak-compartido.log`, `idp-compartido.log` |
| **E4.4** (añadido) | `authorizationUrl` con el **alias interno** (`idp:8080`) | I1 en rojo | **Todo S4 en rojo**: Chromium no resuelve el nombre (`net::ERR_NAME_NOT_RESOLVED`). Es la otra cara de E4.2: el canal del navegador **sí** exige la dirección pública. | `20261201-175923-E4.4` |

Revertidos: son propiedades de la corrida (`-Dexperiment`); cada test crea su realm consumidor desde cero.
**Refuerzo posterior (REQ-12, X5)**: I2 incluye un oráculo de canal (el `POST …/token` debe llegar al IdP desde la IP de Toxiproxy). Con E4.2, I2 ahora falla (`../results/20261201-194602/s4-E4.2`); ver `adecuacion-REQ-12.md` §3.

**Cada test de S4 se vio fallar**: I1 e I2 con E4.4; I3 e I7 con el sistema intacto (H-6, H-7); I4 e I5 con E4.1; I6 con E4.2.

## 5. Desvío respecto de REQ-08: cómo se inyecta "IdP caído" (I6)

REQ-08 proponía detener el IdP "después de la redirección, antes del intercambio de código". El primer intento pausó el contenedor desde un `page.route` sobre la vuelta al consumidor (corrida `20261201-172655`), pero Playwright **no intercepta peticiones que llegan por redirección** (302 del IdP), así que la falla nunca se inyectó.
La versión final pone **Toxiproxy delante del *back-channel*** (`toxiproxy:8668 → idp:8080`, la opción "latencia en el back-channel" de REQ-08) y activa un *toxic* `timeout` justo antes de enviar las credenciales. El navegador sigue llegando al IdP; solo Keycloak deja de recibir respuesta.

## 6. Cierre de S4 (estilo laboratorio §8)

| | S4 |
|---|---|
| Conector | K4 (OIDC): *front-channel* por el navegador y *back-channel* (token, JWKS) por Toxiproxy |
| La otra parte | IdP corporativo sustituido por un 2.º Keycloak real (realm `corp`) |
| Oráculo | BD del consumidor (usuario, identidad federada, membresía), lo que ve el usuario (texto y captura), buzón (verificación) |
| Qué mostró romperlo | K4 tiene dos canales y el emisor sigue al del navegador (spike, E4.4). La separación de canales no la garantiza la red (E4.2). Un IdP sin respuesta se corta en el `socket-timeout` (I6). Vincular un dominio al IdP **bloquea** a los usuarios de otros dominios y a los invitados (H-6, H-7; E4.1 lo confirma). |
| Qué no puede mostrar | IdP comerciales (Entra ID, Okta) con otros *claims* y rotación de claves; SAML; *hostname* fijo con TLS; *logout* por *back-channel*; *auto-redirect* por dominio con varios IdP |
