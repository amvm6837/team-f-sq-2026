# Versión bajo prueba — Delivery 3 (REQ-00)

Fecha: 2026-12-07 (America/Bogota). Todo sale de comandos ejecutados.

| Dato | Valor | Fuente |
|---|---|---|
| Proyecto | Keycloak `999.0.0-SNAPSHOT` | `../../delivery2/results/version-bajo-prueba.md` |
| Commit upstream | `d22c7c587818ecf3517c349e9efa199b24623bbe` (https://github.com/keycloak/keycloak/tree/d22c7c587818ecf3517c349e9efa199b24623bbe) | idem (D1 §3, D2 §1) |
| Imagen desplegada | `team-f/keycloak:999.0.0-SNAPSHOT-d22c7c58` | `docker image inspect` → `sha256:737499e34b31642e234b40b4b16b4502717aefc256bbbbbfffee31b48891b328`, creada 2026-12-01T03:25:37Z |
| Cómo se obtuvo | La construyó D2 (REQ-00) desde la copia local verificada byte a byte. **D3 la reutiliza sin cambios** (`pull_policy: never`) | `../../delivery2/results/version-bajo-prueba.md` §2 |
| Feature | Organizations, habilitada por realm en el realm base (`organizationsEnabled: true`) | `../deploy/realm/team-f-realm.json` |
| Imagen de E1.2 | `team-f/keycloak:999.0.0-SNAPSHOT-d22c7c58-E1.2`: la misma, con `Organizations.class` recompilada a partir de la mutación `../experiments/e1.2/mutacion.diff`. **Solo** se usa durante E1.2 | `../experiments/e1.2/Dockerfile` |

Cada corrida registra el id de la imagen usada en `results/<corrida>/entorno.txt` (`imagen_keycloak=`).

Imágenes auxiliares (tag + digest, en `../docker-compose.yml`):
- `postgres:17.6-alpine@sha256:ef257d85f76e48da1c64832459b59fcaba1a4dac97bf5d7450c77753542eee94`
- `axllent/mailpit:v1.33.1@sha256:aef2aacc11f075ec0fb6874275ee4a421e688e11a96ebb296134d1735c7761ce`
- Runner: `python:3.12-slim-bookworm` (por tag, **sin digest fijado**: pendiente) + Chromium/chromedriver 156.0.8078.129 (Debian), pytest 8.3.4, requests 2.32.3, selenium 4.27.1, tzdata 2025.2
