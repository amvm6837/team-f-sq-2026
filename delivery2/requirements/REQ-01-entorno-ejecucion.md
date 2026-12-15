# REQ-01 — Entorno de ejecución: Maven + Testcontainers + Playwright (y plan B en AWS)

## Objetivo
Un entorno donde **los tests crean sus dependencias** (PDF §3.4) y que corre dentro del contenedor Maven de D1 (decisión D-3), con Playwright disponible (D-5). A diferencia de D1, aquí **no** hay servicios de base de datos ni correo en Compose: Compose solo aloja el *runner*; PostgreSQL, Keycloak, Mailpit, Toxiproxy y el IdP los crea Testcontainers en cada corrida (lab §3.2: "There is no docker-compose.yml").

## Insumos
- `../../delivery1/docker-compose.yml` (servicio `java-tests`, imagen `maven:3.9.11-eclipse-temurin-21`, volumen `m2-cache`) — se **copia el patrón**, no se edita.
- `../../delivery1/results/versiones-herramientas.txt` (Docker Desktop 29.8.2 sobre WSL2, 32 CPU, ~46 GB).

## Requisitos
1. `delivery2/docker-compose.yml` con, al menos:
   - **`it`**: basado en `maven:3.9.11-eclipse-temurin-21` (si Playwright necesita librerías del sistema, una imagen derivada mínima en `delivery2/docker/it/Dockerfile` con tag fijo; documentar por qué). Monta `../keycloak` (para el Dockerfile y el tar de REQ-00), `./it`, `./contracts`, `./results`, el **socket de Docker** (`/var/run/docker.sock`) y volúmenes para `~/.m2` y la caché de navegadores de Playwright.
   - **`ui-contract`**: para el lado consumidor de REQ-09 (vitest en `js/apps/admin-ui`). Se reutiliza el patrón de `ui-tests` de D1 (Node 24.22.2 + pnpm 11.1.1) con su propio nombre de proyecto y volúmenes, sin depender de que D1 esté levantado.
   - Nombre de proyecto Compose propio (`team-f-delivery2`) para no chocar con `team-f-delivery1`. La caché Maven de D1 puede montarse como volumen externo solo lectura/compartido si acelera; documentar la decisión.
2. Variables para Testcontainers dentro de un contenedor en Docker Desktop: `TESTCONTAINERS_HOST_OVERRIDE=host.docker.internal` (los puertos mapeados se alcanzan por ahí) y lo que el smoke test demuestre necesario (p. ej. `TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE`). **Ryuk habilitado** (limpieza garantizada aunque se interrumpa la corrida).
3. Proyecto `delivery2/it`: Maven, Java 21, JUnit 5, Testcontainers (módulos PostgreSQL y Toxiproxy), driver JDBC de PostgreSQL, cliente HTTP (`java.net.http` + Jackson recomendado: se ve el conector a nivel de cable), Playwright para Java. Versiones **exactas** fijadas en el `pom.xml` y registradas en `results/versiones-herramientas.txt`. Surefire con reporte XML por test.
4. Playwright: navegador (Chromium) instalado de forma reproducible (comando documentado, caché en volumen). Si Playwright-Java no funciona en este contenedor, alternativa documentada: Playwright de Node en el servicio `ui-contract` (misma herramienta que `admin-ui`), sin cambiar los casos.
5. `delivery2/README.md`: cómo construir el entorno, cómo correr cada suite (lo completa REQ-11), cómo limpiar.

## Smoke tests (antes de escribir casos reales)
- **SM-1** Testcontainers desde `it`: arranca un PostgreSQL efímero, consulta `SELECT 1`, y comprueba que el **puerto mapeado es aleatorio** (dos corridas → puertos distintos). Guardar salida.
- **SM-2** Red propia: dos contenedores en una `Network` se ven por alias (p. ej. Keycloak → `postgres:5432` interno) y el test los ve por `host.docker.internal:<puerto mapeado>`.
- **SM-3** Playwright: abre una página servida por un contenedor efímero (p. ej. la página de Mailpit) por su URL mapeada y lee un texto.
- **SM-4** Limpieza: al terminar, `docker ps` con la etiqueta de Testcontainers no muestra contenedores de la corrida.

## Plan B — AWS (D-1)
Se activa solo con el motivo documentado en REQ-00 §4. Mismo arnés, mismo Compose, **sin** puertos fijos:
- Un host Linux en AWS (p. ej. EC2) con Docker; se copia/clona el repo y se corre exactamente el mismo comando de REQ-11. Registrar región, tipo de instancia, AMI, versión de Docker.
- Credenciales de AWS **nunca** en el repo ni en `results/`; la instancia se detiene al terminar (anotar costo aproximado).
- Los resultados se traen a `delivery2/results/` con la indicación de que se generaron en AWS.

## Criterios de aceptación
- [x] SM-1…SM-4 en verde, salidas en `results/smoke-*.txt`.
- [x] `docker compose run --rm it <comando>` funciona en la máquina del equipo sin instalar JDK en Windows.
- [x] Ninguna dirección/puerto del host escrito en código o configuración de tests (búsqueda documentada).
- [x] Versiones de todas las herramientas e imágenes registradas con tag fijo y digest.

## Bitácora

- **2026-11-30** — Hecho hasta SM-1…SM-4 (alcance de la sesión). Comando: `bash scripts/smoke.sh` → exit 0 en 3 corridas (`results/smoke-20261130-*.txt`), con puertos mapeados distintos entre arranques y entre corridas. Controles negativos: con `TESTCONTAINERS_HOST_OVERRIDE=localhost` el smoke falla (`results/req-01/control-negativo-host-localhost.log`); si se mata el runner a mitad de corrida, Ryuk limpia en unos 14 s (`results/req-01/control-interrupcion-ryuk.txt`). Ajustes: `libatomic1` en la imagen `it` (el Node del driver de Playwright-Java no arrancaba) y `PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD=1`. Toxiproxy declarado en el pom, pero su imagen se fija en REQ-05. Plan B AWS no activado. Detalle: `../bitacora/2026-11-30-req00-req01.md`.
