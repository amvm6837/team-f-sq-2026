# Delivery 1: entorno de ejecución (Equipo F)

Las suites de prueba corren en Docker, con un servicio por tier (patrón del Laboratorio 1 §3).
No hace falta instalar Java, Maven, Node ni PostgreSQL en la máquina.
Versión bajo prueba y versiones de herramientas: [`results/version-bajo-prueba.md`](results/version-bajo-prueba.md).

## Prerrequisitos

| | |
|---|---|
| Docker Desktop | Con backend WSL2. Probado con Engine 29.8.2 y Compose v5.5.1 en Windows 11 Pro. |
| RAM para Docker | **8 GB o más (recomendado)**. Maven corre con `-Xmx3g` (`MAVEN_OPTS`) y compila `keycloak-services`, que tiene 1630 fuentes. Con menos memoria, javac puede fallar por OOM. *No se midió el pico real; el equipo de prueba tenía 43.6 GiB asignados.* |
| Disco | Unos **3.5 GB**, medidos con `docker system df -v`. Imágenes: maven 801 MB, keycloak 762 MB, ui-tests 420 MB, postgres 398 MB. Volúmenes: node_modules 358 MB, pnpm-store 342 MB, m2-cache 192 MB, kc-db-data 71 MB. Además, `target/` dentro de `keycloak/` (unos 30 MB). |
| Red | Solo para la primera descarga de imágenes, dependencias Maven y paquetes npm. |
| Shell | PowerShell o Git Bash. La ruta del repo puede tener espacios; se probó en `D:\PERSONAL\UN\Diplomado Arquitectura\...`. |

## Primer arranque

Todos los comandos se ejecutan desde la carpeta `delivery1/`.

```powershell
docker compose up -d kc-db                 # 1. PostgreSQL 17.6 (volumen kc-db-data)
docker compose run --rm kc-schema          # 2. Keycloak 26.8.0 migra el esquema con Liquibase y termina (~25 s)
docker compose run --rm schema-check       # 3. Verifica ORG / ORG_DOMAIN contra el contrato: "SCHEMA-CHECK PASS: 25 de 25"
docker compose run --rm java-tests build   # 4. Compila keycloak-services y sus módulos (-am) e instala en ~/.m2 (~13 min la 1a vez)
docker compose run --rm ui-tests install   # 5. pnpm install de admin-ui y sus libs del workspace (~10 s)
```

`kc-db` solo queda *healthy* cuando ya existen las tablas `org` y `org_domain`, no basta con que PostgreSQL acepte conexiones.
Por eso los servicios que dependen de la BD esperan a que termine el paso 2.

## Un solo comando: todas las suites con veredicto por test (REQ-06)

```powershell
docker compose up -d kc-db                        # si no está arriba (el runner NO la arranca)
pwsh ./run-tests.ps1                              # o: powershell -ExecutionPolicy Bypass -File .
un-tests.ps1
pwsh ./run-tests.ps1 -Tier api                    # un solo tier: datos | logica | api | ui (se pueden combinar)
```

El runner ejecuta, en orden: datos (`sql-tests`), lógica y API (`java-tests`) y UI (`ui-tests`).
Imprime `PASS|FAIL|ERROR <ID> <descripción>` por test, un resumen por tier y un resumen global.
El veredicto sale de los reportes reales: salida del oráculo SQL, XML de Surefire y JUnit de vitest.

Códigos de salida:
- **0**: todo PASS.
- **1**: hay algún FAIL.
- **2**: algún tier no produjo veredicto (por ejemplo, `kc-db` apagada o un error de compilación).

Todo queda en `results/<yyyyMMdd-HHmmss>/` (logs, `surefire/`, `ui-junit.xml`, `resumen.txt`), con copia en `results/latest/`.
Última corrida: **114/114 PASS** (datos 42, lógica 25, API 35, UI 12).
Verificación del propio runner (una falla por tier y la BD caída): `bash delivery1/scripts/verificar-runner.sh`, desde la raíz del repo.

## Ejecutar cada suite por separado

```powershell
docker compose run --rm sql-tests                          # todos los tests/sql/*.sql (ON_ERROR_STOP=1)
docker compose run --rm sql-tests archivo.sql              # uno solo (nombre relativo a tests/sql, SIN "/" inicial)
docker compose run --rm java-tests test OrganizationMemberValidatorTest   # patrón -Dtest de surefire
docker compose run --rm ui-tests test src/organizations/DetailOrganization.test.tsx
```

Suites disponibles. Los veredictos de la última corrida están en `results/`, y el diseño de casos en `evidence/diseno-REQ-02-03-04.md`.

| Tier | Comando | Casos |
|---|---|---|
| Datos (REQ-02) | `docker compose run --rm sql-tests` | `tests/sql/10-org.sql` (22) y `20-org-domain.sql` (20). Imprime `PASS/FAIL <ID>` por caso y `RESUMEN`. Cada suite corre en una transacción con `ROLLBACK` |
| Lógica (REQ-03) | `docker compose run --rm java-tests test OrganizationMemberValidatorTest` | 25 |
| API (REQ-04) | `docker compose run --rm java-tests test 'OrganizationsResourceTest,OrganizationResourceTest'` | 35 |
| UI (REQ-05) | `docker compose run --rm ui-tests test src/organizations/DetailOrganization.test.tsx` | 12 |

`results/java-veredictos.txt` tiene el veredicto por caso Java con su ID; se extrae de `results/surefire/TEST-*.xml`.

**Prueba de aislamiento de red** (REQ-04): `docker compose -f docker-compose.yml -f docker-compose.sin-red.yml run --rm java-tests test '<Patrón>' -o`.
Corre en un contenedor sin interfaz de red y con Maven offline.

**Inyección de fallas en producción** (REQ-03/04/05, base de REQ-08), desde la raíz del repo:
`bash delivery1/scripts/inyectar-falla.sh <ID> <archivo-bajo-keycloak> <tests> delivery1/scripts/mutaciones/<mutación>.py [java|ui|runner]`.
El script aplica la mutación, ejecuta los tests, guarda el diff y el veredicto, y **revierte** con `git checkout`.
Si el archivo no queda idéntico a HEAD, sale con código 3.
Cada corrida tarda unos 5 min, porque `keycloak-services` se recompila entero.

Los tests Java viven en `keycloak/services/src/test/java/...`, en el mismo paquete que la clase.
Los de UI viven en `keycloak/js/apps/admin-ui/src/...` (CLAUDE.md, regla 5).
Cada servicio devuelve un exit code distinto de 0 si algún test falla.
Se comprobó inyectando fallas: ver `results/smoke-*.txt` y `results/schema-check-falla-inyectada.txt`.

### Git Bash: conversión de rutas

Git Bash (MSYS) convierte en rutas de Windows los argumentos que empiezan por `/`.
Por ejemplo, `/tests/x.sql` llega al contenedor como `C:/Program Files/Git/tests/x.sql`.
Por eso `sql-tests` recibe nombres relativos.
Si hace falta pasar una ruta absoluta del contenedor (por ejemplo `-Doutput=/workspace/...` a Maven), anteponga `MSYS_NO_PATHCONV=1` al comando.
PowerShell no tiene este problema.

## Cobertura y mutación (REQ-07)

Análisis y números en `evidence/adecuacion-REQ-07.md`; reportes en `results/`.
En Git Bash, anteponga `MSYS_NO_PATHCONV=1` al comando de UI.

```powershell
docker compose run --rm java-tests test 'OrganizationMemberValidatorTest,OrganizationsResourceTest,OrganizationResourceTest' -Psq-adecuacion   # JaCoCo -> keycloak/services/target/site/jacoco
docker compose run --rm java-tests mvn -pl services -Psq-adecuacion test-compile org.pitest:pitest-maven:mutationCoverage                    # PIT -> keycloak/services/target/pit-reports (~5 min)
docker compose run --rm ui-tests test src/organizations/DetailOrganization.test.tsx --coverage.enabled=true --coverage.provider=v8 --coverage.include=src/organizations/DetailOrganization.tsx --coverage.reporter=text --coverage.reporter=html --coverage.reportsDirectory=/results/cobertura-ui
```

Mutación del esquema (30 mutantes, cada uno se revierte), desde la raíz: `bash delivery1/scripts/mutacion-esquema.sh`.

## Experimentos de falla y sustentación (REQ-08)

Desde la raíz del repo, en Git Bash:

```bash
bash delivery1/experiments/run-experiment.sh FX-4      # uno: aplica, ejecuta el runner, compara y REVIERTE siempre
bash delivery1/experiments/run-experiment.sh todos      # FX-1…FX-15 (~17 min), salida en results/experiments/
bash delivery1/experiments/run-experiment.sh restaurar  # si un experimento se interrumpió de golpe
```

- Definiciones y garantías: `experiments/README.md`.
- Guion de la demo (3 min 22 s medidos) y preguntas probables: `SUSTENTACION.md`.
- **No lance dos lotes a la vez.** El driver tiene un candado; si queda colgado, bórrelo y ejecute `restaurar`.

## Documento entregable (REQ-09)

```bash
python -I delivery1/scripts/documento.py     # regenera tablas desde results/ y verifica la trazabilidad (falla si hay huérfanos)
python -I delivery1/scripts/generar-pdf.py   # evidence/team-F-p1-es.md -> delivery1/team-F-p1.pdf (requiere python-markdown y Chrome o Edge)
```

Fuente única: `evidence/team-F-p1-es.md`. Catálogo de casos: `scripts/casos.py`.

## Tiempos medidos (2026-11-30, 32 CPU, Docker Desktop/WSL2, fuentes montadas desde NTFS)

| Paso | Tiempo | Evidencia |
|---|---|---|
| `kc-schema` (migración Liquibase completa en BD vacía) | 24 s | `results/kc-schema-run.log` |
| `java-tests build`, primera vez (`-pl services -am install -DskipTests`, 16 módulos, `~/.m2` vacío) | **12 min 42 s** (`keycloak-services`: 5 min 31 s) | `results/java-build-primera-compilacion.log` |
| `java-tests compile` justo después del build (javac recompila 1630 + 145 fuentes por "changed dependency") | 4 min 34 s | `results/java-compile-con-cache.log` |
| `java-tests compile` con caché caliente ("Nothing to compile") | **1 min 25 s** | `results/java-compile-con-cache-2.log` |
| `java-tests test <1 clase>` (test-compile y surefire) | unos 2 min 10 s | `results/smoke-java-tests.txt` |
| `ui-tests install`, primera vez (832 paquetes) | 8 s | `results/ui-install-primera.log` |
| `ui-tests test` primera vez (wireit compila keycloak-admin-client con Kiota y ui-shared, luego vitest) | 20 s | `results/ui-organizationform-control-positivo.log` |
| `ui-tests test` con caché de wireit | unos 8–11 s | `results/smoke-ui-tests.txt`, `results/powershell-ejecucion.txt` |

Con caché caliente, la mayor parte del tiempo de Maven se va en revisar el estado de miles de archivos a través del montaje de Windows, no en compilar.

## Limpiar

```powershell
docker compose down -v        # borra contenedores Y volúmenes: BD, ~/.m2, pnpm-store, node_modules
```

Después de `down -v` hay que repetir el primer arranque completo.
Para conservar las cachés y solo detener la BD, use `docker compose down` sin `-v`.
Las salidas de build que quedan en `keycloak/` (`target/`, `.wireit/`, `.kiota/`, `lib/`, `dist/`, `src/generated/`) las ignora el `.gitignore` raíz.

## Archivos

| Archivo | Para qué |
|---|---|
| `docker-compose.yml` | Servicios `kc-db`, `kc-schema`, `schema-check`, `sql-tests`, `java-tests`, `ui-tests`. Todas las imágenes tienen tag fijo. |
| `docker/kc-schema/create-schema.sh` | Espera a `kc-db` y ejecuta `kc.sh export`: inicializa la BD, aplica Liquibase y termina. |
| `docker/kc-schema/schema-check.sql` | Vuelca el catálogo y verifica 25 expectativas del contrato de datos. Falla con error si alguna no se cumple. |
| `docker/sql-tests/run-sql.sh` | Ejecuta cada `.sql` con `psql -v ON_ERROR_STOP=1` y da un veredicto por archivo. |
| `docker/java-tests/run-java.sh` | Modos `build`, `compile`, `test <patrón>` y `mvn <args>`. Usa `-nsu` para no reemplazar los SNAPSHOT locales. |
| `docker/ui-tests/Dockerfile`, `run-ui.sh` | Node 24.22.2 con pnpm 11.1.1, más libssl3/libicu72 para Kiota. Modos `install`, `test [filtro] [args vitest]` y `pnpm <args>`. |
| `run-tests.ps1` | **Comando único** (REQ-06). |
| `docker-compose.sin-red.yml` | Override sin red para `java-tests` (REQ-04). |
| `scripts/huella-fuentes.sh` | Huella reproducible de la versión bajo prueba (REQ-00). |
| `scripts/inyectar-falla.sh`, `scripts/mutaciones/*.py` | Experimentos de "romper a propósito" en producción, con reversión verificada. |
| `scripts/verificar-runner.sh` | Verifica que el runner detecta una falla por tier y la BD caída (REQ-06). |
| `scripts/mutacion-esquema.sh` | Mutación del esquema `ORG`/`ORG_DOMAIN` (REQ-07). |
| `scripts/jacoco-alcance.py`, `scripts/pit-resumen.py` | Resúmenes de JaCoCo y PIT, por clase y por alcance (REQ-07). |
| `experiments/` | Experimentos FX-1…FX-15 y su driver (REQ-08). |
| `SUSTENTACION.md` | Guion de la sustentación (REQ-08). |
| `scripts/casos.py`, `scripts/java-ids.py`, `scripts/documento.py`, `scripts/generar-pdf.py`, `scripts/aplicar-parche.py` | Catálogo de casos, trazabilidad, documento y PDF (REQ-09). |
| `team-F-p1.pdf` | **Entregable**, generado desde `evidence/team-F-p1-es.md`. |
| `.env.example` | Credenciales **solo de prueba**. El compose ya trae estos valores por defecto; `.env` está en `.gitignore`. |
| `.gitattributes` | Fuerza LF en `*.sh`, `*.sql`, `Dockerfile` y `*.yml`, que se ejecutan dentro de contenedores Linux. |

## Cambios de build fuera de `delivery1/`

En `keycloak/services/pom.xml`. Son **cambios de build y de test, no de producción**:
- `mockito-core` y `mockito-junit-jupiter` 5.21.0, con `scope test`.
  Es la misma versión que gestiona el BOM de Quarkus de esta copia.
  Hace falta para los dobles de REQ-03/REQ-04, incluido `mockStatic(Organizations.class)`.
- Configuración de Surefire `JUnit5Xml30StatelessReporter` con `usePhrasedTestCaseMethodName`.
  Los reportes XML usan el `@DisplayName`, que empieza con el ID del caso.
- Perfil `sq-adecuacion` (JaCoCo 0.8.16, PIT 1.30.2). Solo se activa con `-Psq-adecuacion`.

En `keycloak/js/apps/admin-ui/package.json` y `keycloak/js/pnpm-lock.yaml`: devDependency `@vitest/coverage-v8` 4.1.11, para la cobertura de UI (REQ-07).

Tests nuevos en `keycloak/services/src/test/java/org/keycloak/organization/`: `validator/OrganizationMemberValidatorTest.java` y `admin/resource/{OrganizationResourceTestSupport,OrganizationsResourceTest,OrganizationResourceTest}.java`.
Hay una copia idéntica en `delivery1/tests/java/`.
