# REQ-00 — Fijar la versión bajo prueba

## Objetivo
Que el documento identifique sin ambigüedad qué código se probó (PDF §4.1 sección 2 pide "URL del repositorio con la versión bajo prueba").

## Decisión tomada
Se usa **la copia local** en `team-f-sq-2026/keycloak/` tal como está (`999.0.0-SNAPSHOT`, sin `.git`). No se actualiza ni se cambia por otra versión.

## Nota
El esquema de BD se materializa con la imagen oficial `quay.io/keycloak/keycloak:26.8.0` (ver REQ-01). Registrar en `version-bajo-prueba.md` que lógica, API y UI se prueban sobre `999.0.0-SNAPSHOT` y que datos se prueba sobre el esquema 26.8.0, verificado contra los changelogs locales.

## Tareas
1. Registrar en `delivery1/results/version-bajo-prueba.md`:
   - versión del `pom.xml` raíz,
   - huella reproducible del árbol de fuentes de los módulos usados (hash agregado de `services/src/main`, `model/jpa/src/main`, `js/apps/admin-ui/src`), fecha de cálculo y comando usado,
   - origen de la copia (preguntar al equipo: rama/fecha de descarga de github.com/keycloak/keycloak; si se conoce el commit, anotarlo).
2. Registrar las versiones de herramientas que se usarán (JDK, Maven, Node, npm, PostgreSQL, imágenes Docker con tag fijo).
3. Si el repo del equipo (`team-f-sq-2026`) está en GitHub, anotar su URL y el commit de la entrega corregida (se completa al final, en REQ-09).

## Criterios de aceptación
- [x] Existe `results/version-bajo-prueba.md` con versión, huella, fecha y comando.
- [x] Ninguna imagen Docker usa `latest`; todas tienen tag fijo. Las cuatro se verificaron con `docker pull`/`docker image inspect`, y sus digests están en `results/versiones-herramientas.txt`.
- [x] La sección 2 del documento cita este archivo. Por ahora se agregó en `evidence/team-F-p1-es.md` §2, junto con el commit upstream. **REQ-09 debe conservar la cita al reescribir el documento.**

## Bitácora
- 2026-11-30 · `git rev-parse HEAD:keycloak/<módulo>` y `bash delivery1/scripts/huella-fuentes.sh <clon-upstream>` → huella agregada `bb37ff47…cbac8`, sin cambios pendientes en los módulos (`results/huella-fuentes.txt`).
- 2026-11-30 · `git clone --filter=blob:none --no-checkout --shallow-since=2026-06-01 --single-branch --branch main https://github.com/keycloak/keycloak.git` (en scratchpad, fuera del repo) y búsqueda de árboles iguales → **un único commit coincide en `services/src/main`, `model/jpa/src/main` y `js/apps/admin-ui/src`: `d22c7c587818ecf3517c349e9efa199b24623bbe`** (2026-11-26).
- 2026-11-30 · `git ls-tree -r` local contra `d22c7c58` → 0 archivos modificados, 0 archivos solo locales y 125 archivos de upstream ausentes (dotfiles, `.github/`, `.mvn/`, scripts `bin/`, un `.jar` de prueba). Detalle en `results/diff-copia-local-vs-upstream.txt`.
- 2026-11-30 · Se extrajo `org.keycloak.keycloak-model-jpa-26.8.0.jar` de la imagen y se ejecutó `diff --strip-trailing-cr` contra los changelogs locales → 25.0.0, 26.0.0 y 26.5.0 idénticos. 26.8.0 difiere solo en precondiciones (`onSqlOutput`, drops de índices de sesiones); el DDL de ORG/ORG_DOMAIN es el mismo (`results/changelog-diff-imagen-vs-local.txt`).
- 2026-11-30 · `docker pull` e `inspect` de `postgres:17.6-alpine`, `quay.io/keycloak/keycloak:26.8.0`, `maven:3.9.11-eclipse-temurin-21` y `node:24.22.2-bookworm-slim`, más `mvn -v`, `node -v` y `pnpm -v` dentro de los contenedores → `results/versiones-herramientas.txt`.
- **Pendiente:** (a) que el equipo confirme cómo descargó la copia (zip o clon). La huella ya fija el commit sin depender de esa respuesta. (b) El commit de la entrega corregida en `github.com/amvm6837/team-f-sq-2026` se anota en REQ-09.
