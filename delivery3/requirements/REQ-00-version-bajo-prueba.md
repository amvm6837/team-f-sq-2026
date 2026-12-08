# REQ-00 — Versión bajo prueba

## Objetivo
Fijar qué Keycloak se despliega y verifica, para cumplir la sección 2 del documento: "URL del repositorio con la versión bajo prueba".

## Insumos
- `../../delivery2/results/version-bajo-prueba.md`: la imagen `team-f/keycloak:999.0.0-SNAPSHOT-d22c7c58`, construida en D2 desde la copia local.

## Tareas
1. Reutilizar la imagen de D2 sin reconstruirla (`pull_policy: never` en `../docker-compose.yml`). Si no existe: `bash ../../delivery2/scripts/req00-build-dist.sh` y la suite `req00` de D2.
2. Registrar en `../results/version-bajo-prueba.md`: commit, imagen e id, e imágenes auxiliares con digest.
3. Que cada corrida registre el id de la imagen usada (`entorno.txt`).

## Criterios de aceptación
- [x] Imagen `sha256:737499e3…` presente y usada; commit `d22c7c58` con enlace.
- [x] `entorno.txt` de cada corrida lleva `imagen_keycloak=`.

## Bitácora
- **2026-12-07** — Hecho. `docker image inspect` → `sha256:737499e34b31…`, la misma que D2. Detalle: `../bitacora/2026-12-07-req00-a-req10.md`.
