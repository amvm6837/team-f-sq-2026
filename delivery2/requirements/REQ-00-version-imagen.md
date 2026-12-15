# REQ-00 — Versión bajo prueba e imagen local de Keycloak

## Objetivo
Que la versión bajo prueba de D2 sea **la misma copia local de D1** (`999.0.0-SNAPSHOT` = `main@d22c7c58`) y que los tests la ejecuten como contenedor (decisión D-1), con un plan B en AWS si el despliegue local no funciona.

## Insumos
- `../../delivery1/results/version-bajo-prueba.md`, `huella-fuentes.txt`, `versiones-herramientas.txt` (se citan, no se modifican).
- `../../keycloak/quarkus/dist` (produce `keycloak-999.0.0-SNAPSHOT.tar.gz`) y `../../keycloak/quarkus/container/Dockerfile` (acepta `KEYCLOAK_DIST` como tar local; ver su `README.md`).

## Tareas
1. **Spike de construcción (máx. ~1 h de cómputo)** dentro del contenedor Maven de D-3 (REQ-01), reutilizando la caché `~/.m2` de D1:
   - construir la distribución con sus módulos dependientes y sin tests;
   - registrar duración, memoria usada y log completo en `results/build-dist.log`;
   - si el build exige Node/pnpm para los temas/consolas, dejar constancia de cómo los obtuvo (plugin de Maven, versión) y si requirió red.
2. **Imagen**: construir la imagen a partir del Dockerfile oficial con el tar local. Preferencia: que la construya **el propio arnés** con Testcontainers a partir del Dockerfile (como el lab construye `sq-logic` en S4), con un nombre/tag fijo que permita reutilizarla entre corridas (p. ej. `team-f/keycloak:999.0.0-SNAPSHOT-d22c7c58`), para no reconstruir en cada suite.
3. Verificar que la imagen arranca con PostgreSQL y que la feature Organizations está activa (endpoint `/admin/realms/{realm}/organizations` responde). Guardar `results/imagen-keycloak.txt` con: ID de imagen, tamaño, versión que reporta el servidor (server info) y la huella de fuentes de D1 que la originó.
4. **Criterio de paso a plan B (AWS)**: si el build no termina, la imagen no arranca o el host local no soporta el entorno de REQ-01 (memoria, WSL2, socket Docker), se documenta el motivo exacto y se ejecuta REQ-01 §Plan B. **No** se cae a la imagen oficial 26.8.0 ni a puertos fijos sin una nueva decisión del equipo.
5. Registrar en `results/version-bajo-prueba.md` (de D2): URL `https://github.com/keycloak/keycloak/tree/d22c7c587818ecf3517c349e9efa199b24623bbe`, versión, cita a la huella de D1, imagen construida, y versiones fijadas de todas las imágenes auxiliares (PostgreSQL, Mailpit, Toxiproxy, Playwright/navegador) con su digest.

## Criterios de aceptación
- [x] Existe la imagen local de Keycloak construida desde la copia de `../../keycloak`, con su ID/digest registrado.
- [x] Un arranque de prueba (sin tests aún) contra PostgreSQL efímero llega a *ready* y responde el endpoint de organizaciones; log en `results/`.
- [x] Ninguna imagen usa `latest`; todas tienen tag fijo y digest registrado.
- [x] Si se activó el plan B, el motivo está documentado con el error real y la versión bajo prueba sigue siendo la misma imagen.

## Bitácora

- **2026-11-30** — Hecho. `bash scripts/req00-build-dist.sh --fresh`: build en 2 min 37 s; un primer intento de 5 min 16 s falló por CRLF. Imagen construida y verificada con `docker compose run --rm it mvn -B test -Dgroups=req00` → PASS en 2 corridas (`results/req-00/imagen-y-arranque*.log`, `results/imagen-keycloak.txt`, `results/version-bajo-prueba.md`). Hallazgos de entorno: la copia del equipo no trae los 7 scripts `bin/` de upstream (se restauraron en la copia de build, verificados por hash); el Dockerfile oficial usa `ubi9`/`ubi9-micro` sin tag (se fijaron en memoria). Plan B no activado. Detalle: `../bitacora/2026-11-30-req00-req01.md`.
