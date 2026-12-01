# Delivery 2 — Verificación a nivel de integración (Equipo F)

Reglas, decisiones D-1…D-5 y plan: [`CLAUDE.md`](CLAUDE.md). Especificaciones: [`requirements/`](requirements/README.md).
Bitácoras de sesión: [`bitacora/`](bitacora/).

## Entorno (REQ-01)

Solo hace falta Docker Desktop (WSL2). No hay que instalar JDK, Maven ni Node en Windows.
Compose **no** levanta dependencias: PostgreSQL, Keycloak, Mailpit, Toxiproxy y el IdP los crea
Testcontainers en cada corrida, en red propia y con puertos aleatorios.

| Servicio | Imagen | Para qué |
|---|---|---|
| `it` | `team-f-delivery2/it:maven-3.9.11-temurin-21-pw-1.65.1` (de `docker/it/Dockerfile`) | Maven + JDK 21 + Testcontainers + Playwright-Java (Chromium) |
| `ui-contract` (perfil `contract`) | `team-f-delivery2/ui-contract:node-24.22.2-pnpm-11.1.1` (copia del patrón `ui-tests` de D1) | Lado consumidor del contrato K2 (REQ-09) |

Cómo funciona Testcontainers dentro de `it` (verificado por SM-1…SM-4):
- `/var/run/docker.sock` montado → habla con el Docker de Docker Desktop.
- `TESTCONTAINERS_HOST_OVERRIDE=host.docker.internal` → los puertos mapeados se alcanzan por ahí
  (con `localhost` falla: ver `results/req-01/control-negativo-host-localhost.log`).
- Ryuk habilitado → limpia aunque la JVM muera (ver `results/req-01/control-interrupcion-ryuk.txt`).

### Primera vez

```bash
cd delivery2
docker compose build it                 # ~1 min
docker compose run --rm it pw-install   # descarga Chromium (Playwright 1.65.1) al volumen pw-browsers
```

### Smoke tests del entorno

```bash
bash scripts/smoke.sh    # Git Bash o Linux; exit 0 solo si SM-1..SM-4 pasan
```

Salida en `results/smoke-<fecha>.txt`; evidencia por caso en `results/smoke-SM{1,2,3}.txt` y `results/smoke-SM3.png`.
En PowerShell, el equivalente de SM-1..SM-3 es `docker compose run --rm it mvn -B test -Dgroups=smoke`.

### Imagen de Keycloak bajo prueba (REQ-00)

```bash
bash scripts/req00-build-dist.sh [--fresh]        # copia ../keycloak al volumen kc-build y compila la distribución (~3 min)
docker compose run --rm it mvn -B test -Dgroups=req00   # construye team-f/keycloak:999.0.0-SNAPSHOT-d22c7c58 si no existe y la arranca
```

El monitor corta el build si pasa de 1 h o si quedan menos de 20 GB libres (`LIMIT_S`, `MIN_FREE_GB`).
Qué se corrige en la copia y por qué: [`results/version-bajo-prueba.md`](results/version-bajo-prueba.md) §2.

### Suites

Las completa REQ-11 (un comando por suite).

### Limpiar

```bash
docker compose down -v   # borra los volúmenes de D2 (cachés Maven, copia de build, navegadores, node_modules)
docker image rm team-f/keycloak:999.0.0-SNAPSHOT-d22c7c58   # fuerza reconstruir la imagen bajo prueba
```

No toca nada de `team-f-delivery1`.

## Decisiones de entorno

- **Caché Maven propia** (`team-f-delivery2_m2-cache`), no la de D1. Así no se arriesga la caché que
  D1 todavía usa, y el build de REQ-00 no la llena con artefactos `999.0.0-SNAPSHOT`.
- **`../keycloak` se monta en solo lectura** en `it`. REQ-00 compila desde una copia en un volumen propio.
- **Navegadores en un volumen, no en la imagen**: la imagen solo trae las librerías del sistema que
  pide `playwright install-deps chromium`. `PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD=1` evita que
  `Playwright.create()` descargue también Firefox y WebKit.
