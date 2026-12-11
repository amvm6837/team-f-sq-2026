# REQ-01 — Despliegue con un solo comando y control de los datos de prueba (PDF §3.3, Lab 3 §3)

## 1. El sistema y su frontera

```
            pruebas de sistema (contenedor system-tests: pytest + requests + Selenium/Chromium)
                 │ estímulo / respuesta                          ▲ observación: qué correo se envió
                 ▼                                               │
 ┌──── KEYCLOAK DESPLEGADO · docker compose · caja negra ───────┼──────────────────────────────┐
 │  ■ keycloak:8080 (host: localhost:18080)                       │                              │
 │     UI:  /admin/master/console/#/team-f/…  y  /realms/team-f/…  │                              │
 │     API: /admin/realms/team-f/organizations/…                  │                              │
 │           │ (interno)                                          │                              │
 │           ▼                                     SMTP           │                              │
 │     kc-db: PostgreSQL 17.6 (sin puerto publicado)   ──────▶  mailpit (externo, Mailpit 1.33.1)
 └──────────────────────────────────────────────────────── host: localhost:18025 (API /api/v1) ┘
  ■ punto de entrada        ── punto de observación        PostgreSQL: interno, no relevante al veredicto
```

| Pieza | Imagen (tag + digest) | Papel |
|---|---|---|
| `keycloak` | `team-f/keycloak:999.0.0-SNAPSHOT-d22c7c58`, id `sha256:737499e3…` (REQ-00) | Sistema bajo prueba. **Único punto de entrada**: la UI y la API por el mismo puerto |
| `kc-db` | `postgres:17.6-alpine@sha256:ef257d85…` | Interno del sistema; no publica puertos y los tests nunca lo leen |
| `mailpit` | `axllent/mailpit:v1.33.1@sha256:aef2aacc…` | Sistema **externo**: el servidor SMTP de la organización. Su API es el **punto de observación**, análogo al *journal* de WireMock del laboratorio |
| `system-tests` (perfil `tests`) | `team-f-delivery3/system-tests:py3.12-selenium-4.27.1` (de `docker/system-tests/Dockerfile`) | Fuera de la frontera: el actor que aplica estímulos. Python 3.12.16, pytest 8.3.4, requests 2.32.3, selenium 4.27.1, Chromium/chromedriver 156.0.8078.129 (Debian bookworm) |

**Entorno parecido a producción.** Keycloak arranca con `start`, no con `start-dev`.
- Usa PostgreSQL real, no la base embebida de desarrollo.
- `TZ=America/Bogota`.
- Usa un SMTP externo real, aunque sustituido por Mailpit.
- **Diferencias con producción** (cada una es un riesgo, Lab 3 §2):
  - HTTP sin TLS (`--http-enabled=true`).
  - *Hostname* dinámico (`--hostname-strict=false`).
  - Un solo nodo, sin clúster.
  - Mailpit no rechaza ni retrasa correos.
  - Admin temporal `admin/admin`.
  - E1.3 materializa una de estas diferencias.

## 2. Un solo comando

```bash
cd delivery3
docker compose up -d --wait        # despliega y espera a que el sistema esté LISTO (≈ 31 s desde cero)
```

Evidencia: `results/referencia/despliegue.log`: `down -v` → `up -d --wait` → `despliegue_s=31` → los tres servicios `healthy`.

**Qué significa "listo".** El *healthcheck* de `keycloak` pide `GET /realms/team-f` y exige `200`, no solo `/health/ready`.
**Así se decidió, por un hallazgo del entorno**:
- con el *healthcheck* original (`/health/ready`), Compose declaró sano a Keycloak a las 19:10:42;
- pero el realm de pruebas se importó **después**, a las 19:10:53;
- la primera corrida tras el despliegue limpio fue **57 INCONCLUSO** (`results/20261207-191047-arranque-inconcluso/`, `HTTPError`).

El criterio de entrada hizo su trabajo: no se reportaron 57 defectos que no existían.

## 3. Cómo se controlan los datos de prueba

| Mecanismo | Qué garantiza |
|---|---|
| **Realm base versionado** `deploy/realm/team-f-realm.json`, importado al arrancar (`--import-realm`) | Estado inicial conocido: realm `team-f`, `organizationsEnabled=true`, registro habilitado, SMTP → `mailpit:1025`, cliente público `sq-login` (para observar si un miembro puede autenticarse), **0 organizaciones y 0 usuarios** |
| **Volumen propio** `team-f-delivery3_kc-db-data` + `docker compose down -v` | Volver al estado inicial borra todo. Nada se comparte con D1, D2 ni con otros proyectos (`name: team-f-delivery3`) |
| **Datos únicos por test** (`unique()`, `unique_domain()`, correos `…-<8 hex>@…`) | Los tests comparten el sistema desplegado, como en el Lab 3 §4.2. Cada uno crea lo que necesita y **ninguno depende de lo que otro dejó**, ni del orden. Por eso la suite se puede repetir sobre un sistema ya usado (corridas `…-190731` y `…-190803`, idénticas) |
| **Oráculos filtrados por identidad única** | Mailpit se consulta por destinatario (`to:"<correo único>"`). Las organizaciones, por nombre exacto (`search` + `exact=true`). Así, los correos y organizaciones de otros tests no contaminan el veredicto |
| **Conteos relativos** | "Nada se creó" se verifica como `count` antes = `count` después, no como un número absoluto |
| **Sin limpieza entre tests** | Decisión deliberada, igual que el laboratorio: los datos quedan para inspección y el aislamiento lo dan los nombres únicos. Lo único que se deshace es lo que rompe un experimento (REQ-07), y se verifica después |

## 4. Puertos

`8080`, `8081` y `5432` del host están ocupados por otros proyectos en la máquina del equipo. Por eso los defaults son `KC_PORT=18080` y `MAILPIT_PORT=18025`, ambos configurables.
Desde el contenedor de pruebas se usan los nombres de la red de Compose (`http://keycloak:8080`, `http://mailpit:8025`). Ningún test escribe un puerto: todo sale de `BASE_URL` y `MAIL_URL`.
