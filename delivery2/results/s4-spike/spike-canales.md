# Spike REQ-08 — K4 con dos canales (navegador ↔ IdP, Keycloak ↔ IdP), sin puertos fijos

Fecha: 2026-12-01. Comando por intento:
`docker compose run --rm it mvn -B test -Dgroups=s4 -Dtest='S4KeycloakIdpTest#i1+i2' -Dsuite=s4-spike -Drun.id=<corrida>`.
Un login feliz (I2), más la conectividad (I1), antes de escribir el resto de S4.

## El problema

| Quién llama al IdP | Desde dónde | Dirección que puede usar |
|---|---|---|
| Navegador (Chromium en el contenedor `it`) | fuera de la red del entorno | `http://host.docker.internal:<puerto mapeado del IdP>` |
| Keycloak consumidor (*back-channel*: token, JWKS, userinfo) | dentro de la red del entorno | `http://idp:8080` (alias interno) |

## Intentos

| Corrida | Configuración del IdP en el consumidor | Resultado | Evidencia |
|---|---|---|---|
| `20261201-172102` | — | El arnés falló antes del login: `Client broker already exists`. Todo realm de Keycloak trae un cliente `broker`; se renombró el cliente OIDC del IdP a `corp-broker`. | `mvn.log` |
| `20261201-172206` | `authorizationUrl` = URL mapeada; `tokenUrl`/`jwksUrl`/`userInfoUrl`/**`issuer`** = alias interno | I1 PASS. I2 FAIL: `Wrong issuer from token. Got: http://host.docker.internal:64719/realms/corp`. **El IdP pone en `iss` la URL del canal donde el usuario se autenticó (el navegador)**, aunque el token se pida por el alias interno. | `keycloak-compartido.log:77` |
| `20261201-172348` | igual, pero `issuer` = URL mapeada | I2 FAIL: `Failed to invoke url [http://idp:8080/…/userinfo]`. En el IdP: `USER_INFO_REQUEST_ERROR … Invalid token issuer. Expected 'http://idp:8080…'`. **`userinfo` exige que el emisor del token coincida con el host por el que se le llama.** | `keycloak-compartido.log:77`, `idp-compartido.log:52` |
| `20261201-172528` | igual + `disableUserInfo=true` (los *claims* salen del ID token, firmado y validado con `jwksUrl`) | **I1 PASS, I2 PASS**: el navegador vuelve a la app con `code`; usuario creado, `federated_identity` = 1, 1 membresía `UNMANAGED` | `mvn.log`, `veredictos.txt` |

## Configuración que funcionó (la que usa `S4KeycloakIdpTest.setupBroker`)

| Parámetro | Valor | Canal |
|---|---|---|
| `authorizationUrl` | `http://host.docker.internal:<puerto mapeado>/realms/corp/protocol/openid-connect/auth` | navegador |
| `issuer` | `http://host.docker.internal:<puerto mapeado>/realms/corp` | el del navegador (así lo emite el IdP) |
| `tokenUrl`, `jwksUrl` | `http://idp:8080/realms/corp/protocol/openid-connect/{token,certs}` | Keycloak (alias interno) |
| `userInfoUrl` | alias interno, pero **desactivado** (`disableUserInfo=true`) | — |
| Cliente en el IdP | `corp-broker`, confidencial, `client_secret_post`, `redirectUris=["*"]` | — |
| Ambos servidores | `KC_HOSTNAME_STRICT=false` | — |

Ningún puerto está escrito a mano: el puerto mapeado sale de `getMappedPort(8080)` después de arrancar el IdP y antes de configurar el broker.

## Qué significa para el contrato K4 (problema de contrato, REQ-13 §8)

El contrato de K4 tiene **dos canales** y el emisor (`iss`) **no es una propiedad del IdP sino del canal** por el que el usuario se autenticó.
Con *hostname* dinámico, `userinfo` solo acepta tokens pedidos por el mismo host del emisor.
En producción esto se resuelve fijando el *hostname* del IdP (`KC_HOSTNAME`). En un entorno efímero con puertos aleatorios no se puede fijar antes de arrancar, así que el *back-channel* por el alias interno solo funciona para `token` y `certs`.
Es una interacción **difícil de verificar** (PDF §4.1 sección 8), no un defecto del sistema bajo prueba.
