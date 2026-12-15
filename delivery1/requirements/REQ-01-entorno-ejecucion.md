# REQ-01 — Entorno de ejecución (Docker, un servicio por tier)

## Objetivo
Que cualquier miembro del equipo (y el profesor) pueda ejecutar todas las suites en Windows con Docker Desktop sin instalar nada más. Responde al feedback: "preparar con anticipación el entorno de ejecución".

## Referencia
Lab 1 §3: `docker-compose.yml` con un servicio de BD, uno de tests SQL, uno de lógica y uno de UI; `docker compose run --rm <servicio>`.

## Insumos
- Carpeta Docker existente del equipo para levantar Keycloak (pendiente de adjuntar al chat; revisar y reutilizar lo útil: imagen, variables, red, base de datos).
- `keycloak/` local (REQ-00).

## Decisión sobre la carpeta Docker del equipo (`devops-grupo-3`, revisada el 2026-11-30)
- Contenido: `Dockerfile` multi-stage sobre `quay.io/keycloak/keycloak:26.8.0` (`KC_DB=postgres`, health y métricas), `docker-compose.yml` con Keycloak y `postgres:17-alpine` con healthcheck, más Terraform, pipelines de GitHub Actions, observabilidad y gameday.
- **Se reutiliza solo** el patrón Keycloak 26.8.0 + `postgres:17-alpine` del `docker-compose.yml`, para el servicio `kc-schema`: arrancar Keycloak contra `kc-db` hasta que esté healthy (Liquibase ya migró) y detenerlo. Se copian las definiciones a `delivery1/`; no se referencia la otra carpeta.
- **No se usa**: Terraform, réplicas, HAProxy, pipelines, observabilidad ni k6. Son de despliegue y operación, no de pruebas de componente. Tampoco se copia su `.env` (tiene credenciales); solo `.env.example`.
- Los tiers de lógica, API y UI **no necesitan Keycloak en ejecución**: se compilan y prueban desde las fuentes locales (`999.0.0-SNAPSHOT`) con Maven y Node.
- **Riesgo de versión (solo afecta al tier de datos):** la imagen es 26.8.0 y la copia local es 999.0.0-SNAPSHOT. La copia local incluye además `jpa-changelog-27.0.0.xml`, que no toca `ORG` ni `ORG_DOMAIN`, y la última modificación de esas tablas está en 26.8.0. Mitigación obligatoria: comparar el catálogo migrado (`results/schema-check.txt`) con las restricciones de los changelogs **locales** (lista en `../CLAUDE.md`). Si hay cualquier diferencia, se documenta como hallazgo y manda la copia local. La alternativa, si difiere, es construir el servidor desde la copia local, que es mucho más costoso.

## Servicios requeridos (en `delivery1/docker-compose.yml`)
| Servicio | Propósito | Requisitos |
|---|---|---|
| `kc-db` | PostgreSQL con el **esquema real** de Keycloak | Tag fijo. Healthcheck que confirme que existen las tablas `ORG` y `ORG_DOMAIN`. Volumen nombrado para no recrear el esquema en cada corrida. |
| `kc-schema` | Crear el esquema en `kc-db` una sola vez | El esquema debe salir de los changelogs Liquibase de **esta** copia de Keycloak (no de un DDL escrito a mano). Opción preferida: ejecutar el servidor Keycloak construido desde la copia local (o la carpeta Docker del equipo, si corresponde a la misma versión) contra `kc-db` hasta que termine la migración y detenerlo. Si la versión de la imagen no coincide con la copia local, documentarlo como riesgo en REQ-09 §9. |
| `sql-tests` | Ejecutar las pruebas SQL (REQ-02) | Cliente `psql` con tag fijo, `ON_ERROR_STOP=1`, depende de `kc-db` saludable. |
| `java-tests` | Ejecutar JUnit (REQ-03, REQ-04) en el módulo `services` | Imagen Maven + JDK de la versión que exige Keycloak. Monta `keycloak/` y un volumen para `~/.m2` (caché: la primera compilación es larga). Debe compilar solo lo necesario (`services` y sus dependencias), saltando tests ajenos al equipo. |
| `ui-tests` | Ejecutar vitest (REQ-05) en `js/apps/admin-ui` | Imagen Node con tag fijo y la versión de pnpm/npm que use el monorepo `keycloak/js`. Volumen para `node_modules`/store. |

## Tareas
1. Revisar la carpeta Docker del equipo y decidir qué se reutiliza (dejar la decisión escrita en este REQ, en la bitácora).
2. Crear `docker-compose.yml` y lo mínimo adicional (Dockerfiles, `.env.example`), todo dentro de `delivery1/`.
3. Agregar a `keycloak/services/pom.xml` la dependencia de test de Mockito (versión fija, scope `test`, compatible con mocks estáticos), porque hoy no está declarada. Registrar este cambio como "cambio de build, no de producción".
4. Documentar en `delivery1/README.md` (crear): prerequisitos (Docker Desktop, RAM recomendada, espacio en disco), primer arranque, tiempos aproximados medidos y cómo limpiar (`down -v`).
5. Prueba de humo: cada servicio de tests arranca y ejecuta **un** test trivial de verificación de entorno, que luego se elimina.

## Criterios de aceptación
- [x] `docker compose up -d kc-db` + creación de esquema deja `ORG` y `ORG_DOMAIN` con las restricciones listadas en `../CLAUDE.md`. Se verificó consultando el catálogo de PostgreSQL y la salida está en `results/schema-check.txt`. Resultado: 25/25 PASS. Además se comprobó que la verificación puede fallar (`results/schema-check-falla-inyectada.txt`).
- [x] `java-tests` compila `services` sin errores. Se midió y anotó el tiempo de la primera compilación y de una compilación con caché. Primera: 12 min 42 s. Con caché caliente: 1 min 25 s. Datos en `README.md` y `results/java-*.log`.
- [x] `ui-tests` instala dependencias y ejecuta vitest en `admin-ui`. El test existente `OrganizationForm.test.tsx` pasa: 6/6 (`results/ui-organizationform-control-positivo.log`).
- [x] Todo corre en Windows (Docker Desktop, rutas con espacios: `D:\PERSONAL\UN\Diplomado Arquitectura\...`). Se probó desde Git Bash y desde PowerShell 7 (`results/powershell-ejecucion.txt`).
- [x] Ningún secreto real en el repo; contraseñas de prueba en `.env.example`. El valor por defecto es `keycloak-test-only`, la BD se publica solo en `127.0.0.1` y `.env` está en `.gitignore`. No se copió el `.env` de `devops-grupo-3`.

## Riesgos
- La ruta contiene espacios: comprobar los montajes de volúmenes.
- La compilación de Keycloak consume mucha memoria: documentar el mínimo de RAM para Docker Desktop.
- Line endings (CRLF) en scripts montados desde Windows: forzar LF en los scripts que se ejecutan dentro de contenedores.

## Bitácora
- 2026-11-30 · **Decisión sobre la carpeta Docker del equipo.** Se aplicó la decisión de arriba: se reutilizó solo el patrón Keycloak 26.8.0 + PostgreSQL 17.
  Se fijó el tag de parche `postgres:17.6-alpine` en lugar de `17-alpine`, que es un tag móvil.
  No se usó la carpeta `devops-grupo-3` directamente; no estaba en el workspace.
- 2026-11-30 · **Desvío menor de `kc-schema`.** En lugar de "arrancar el servidor hasta healthy y detenerlo", se usa `kc.sh export --users skip`.
  Arranca Keycloak sin HTTP, ejecuta Liquibase contra `kc-db` y termina con su propio exit code. Es idempotente.
  El efecto es el mismo y no queda ningún proceso que haya que matar.
- 2026-11-30 · `docker compose up -d kc-db && docker compose run --rm kc-schema` → exit 0 en 24 s; "Initializing database schema. Using changelog META-INF/jpa-changelog-master.xml" (`results/kc-schema-run.log`).
- 2026-11-30 · `docker compose run --rm schema-check` → `SCHEMA-CHECK PASS: 25 de 25`, exit 0 (`results/schema-check.txt`).
  Resultado: PK `ORG(ID)`. NOT NULL en ORG (ID, ENABLED, REALM_ID, GROUP_ID, NAME, ALIAS). Únicos `uk_org_name`, `uk_org_alias`, `uk_org_group`.
  En ORG_DOMAIN: PK `(ID, NAME)` y NOT NULL en ID, NAME, VERIFIED, ORG_ID, REALM_ID, AUTO_REDIRECT. `AUTO_REDIRECT` tiene default `false`.
  También: único `uk_org_domain_realm_name`, `fk_org_domain_org` con ON DELETE CASCADE, `fk_org_domain_idp` con ON DELETE SET NULL, y los 9 changesets ejecutados.
  **Hallazgo:** la PK de `ORG_DOMAIN` es compuesta `(ID, NAME)` (25.0.0-org) y `../CLAUDE.md` no la menciona. REQ-02 debe tenerla en cuenta.
- 2026-11-30 · Falla inyectada `ALTER TABLE org DROP CONSTRAINT uk_org_alias` → `FAIL ORG: UK_ORG_ALIAS`, `SCHEMA-CHECK FAIL: 1 de 25`, exit 3. Se revirtió con `ADD CONSTRAINT` → PASS 25/25 (`results/schema-check-falla-inyectada.txt`).
- 2026-11-30 · `keycloak/services/pom.xml`: se agregaron `mockito-core` y `mockito-junit-jupiter` **5.21.0**, `scope test`. **Cambio de build, no de producción.**
  La versión se tomó de `mvn -pl services help:effective-pom`: el BOM de Quarkus 3.40.1.2 gestiona mockito 5.21.0 y byte-buddy 1.18.8.
- 2026-11-30 · `docker compose run --rm java-tests build` (`mvn -B -nsu -pl services -am install -DskipTests`) → BUILD SUCCESS, 16 módulos, **12 min 42 s**, 0 `[ERROR]` (`results/java-build-primera-compilacion.log`).
- 2026-11-30 · `docker compose run --rm java-tests compile` → 4 min 34 s; justo después del install, javac recompila por "changed dependency" (`results/java-compile-con-cache.log`). En la segunda corrida: "Nothing to compile", **1 min 25 s** (`results/java-compile-con-cache-2.log`).
- 2026-11-30 · `docker compose run --rm ui-tests install`: el primer intento con `node:24.22.2-bookworm-slim` pelado falló.
  El build de `keycloak-admin-client` usa Kiota (.NET), que necesita libicu y libssl.
  Se creó `docker/ui-tests/Dockerfile` (misma base más `libssl3` y `libicu72`) → install 8 s.
- 2026-11-30 · `docker compose run --rm ui-tests test src/organizations/OrganizationForm.test.tsx` → **6/6 passed**, exit 0, 20 s; wireit compiló antes admin-client y ui-shared (`results/ui-organizationform-control-positivo.log`).
- 2026-11-30 · **Pruebas de humo** (un test trivial con oráculo por servicio; verde, luego falla inyectada, luego rojo con exit ≠ 0; al final se eliminó):
  - SQL: `results/smoke-sql-tests.txt`.
  - Java (JUnit 5 + `mockStatic(Organizations.class)` en `org.keycloak.organization.validator`): `results/smoke-java-tests.txt`.
  - UI (vitest + jsdom): `results/smoke-ui-tests.txt`.
  - Los tres archivos de humo se borraron, junto con sus `target/surefire-reports`.
- 2026-11-30 · PowerShell 7.7.0 en la ruta con espacios: `schema-check` PASS 25/25 y `OrganizationForm.test.tsx` 6/6, ambos con exit 0 (`results/powershell-ejecucion.txt`).
- 2026-11-30 · **Incidente corregido.** Al ejecutar `help:effective-pom -Doutput=/…` desde Git Bash, MSYS convirtió la ruta y se creó por error `keycloak/services/C:/…`, con dos XML.
  Se revisó su contenido y se eliminó. El caso quedó documentado en `README.md`, sección "Git Bash: conversión de rutas", y `sql-tests` ahora recibe nombres relativos.
- 2026-11-30 · Se creó `.gitignore` en la raíz con las salidas de build en `keycloak/` (`target/`, `node_modules/`, `.wireit/`, `.kiota/`, `lib/`, `dist/`) y `delivery1/.env`.
  Se verificó que no oculta ningún archivo versionado.
- **Pendiente para REQ-02:** `tests/sql/` todavía tiene los `.sql` de la entrega original, que no funcionan. `docker compose run --rm sql-tests` sin argumentos los ejecutaría y fallaría hasta que REQ-02 los reescriba.
