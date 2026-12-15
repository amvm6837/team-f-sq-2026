# Versión bajo prueba (REQ-00)

Fecha de cálculo: 2026-11-30 (America/Bogota, UTC-5).
Todo lo de este archivo sale de comandos ejecutados. Las salidas completas están en los archivos que se citan.

## 1. Sistema bajo prueba

| Dato | Valor | Fuente |
|---|---|---|
| Proyecto | Keycloak | `keycloak/pom.xml` |
| Versión del `pom.xml` raíz | `999.0.0-SNAPSHOT` | `keycloak/pom.xml`, línea 28 |
| Repositorio upstream | https://github.com/keycloak/keycloak (rama `main`) | — |
| **Commit upstream equivalente** | **`d22c7c587818ecf3517c349e9efa199b24623bbe`** | identificado por huella; ver §3 |
| Fecha y autor de ese commit | 2026-11-26 11:05:57 -0300, `rmartinc` | `git log` del clon upstream |
| Mensaje | "Only allow email parameter in UpdateEmail.requiredActionChallenge is forced Closes #55530" | ídem |
| Enlace | https://github.com/keycloak/keycloak/tree/d22c7c587818ecf3517c349e9efa199b24623bbe | — |
| Copia local | `team-f-sq-2026/keycloak/`, sin `.git`. Se versionó en el repo del equipo en el commit `0237b211` (2026-11-26 09:56 -0500, es decir, unos 50 min después del commit upstream) | `git log` del repo del equipo |
| Repo del equipo | https://github.com/amvm6837/team-f-sq-2026 (commit al calcular la huella: `77003a8b68b0f6fd8d05f5aa090f33aa31d72d7a`; el commit de la entrega corregida se anota en REQ-09) | `git remote -v` |

**Qué se prueba en cada tier:**
- Lógica, API y UI: las fuentes locales `999.0.0-SNAPSHOT` (= upstream `d22c7c58`), compiladas en los contenedores `java-tests` y `ui-tests`.
- Datos: el esquema que crea la imagen oficial `quay.io/keycloak/keycloak:26.8.0` en PostgreSQL.
  El DDL de `ORG` y `ORG_DOMAIN` coincide con el de los changelogs locales.
  Se verificó de dos formas, explicadas en §4.

## 2. Huella reproducible de las fuentes

Comando (desde la raíz del repo del equipo, en Git Bash o Linux):

```
bash delivery1/scripts/huella-fuentes.sh [<clon-de-keycloak-upstream>]
```

Salida completa: [`huella-fuentes.txt`](huella-fuentes.txt).

| Directorio (bajo `keycloak/`) | Hash de árbol git (SHA-1) |
|---|---|
| `services/src/main` | `9789be45346fe131d68c7304235871f1dcbccffd` |
| `model/jpa/src/main` | `eaef96b942bcea0be47c64d235ba492a7a049abb` |
| `js/apps/admin-ui/src` | `65d992b2e63f40ff00bb79603b5f7ed1649d4cc2` |
| `keycloak/` completo | `309a577743e8a9a2f1bf53ba86973d2154b6221b` |
| **Huella agregada** (sha256 de los 3 hashes de módulo, en ese orden) | **`bb37ff478ad2709970b7800ac739e1c545aba231711b1336f4b6094cb89cbac8`** |

Cambios sin commit en esos módulos al calcular la huella: **0**.

**Por qué se usa el hash de árbol git y no un sha256 de los archivos del disco.**
En este equipo `core.autocrlf=true`, así que los archivos del disco tienen CRLF (`file keycloak/pom.xml` muestra "with CRLF line terminators").
Un hash de esos bytes depende del sistema operativo de quien clona.
El hash de árbol git se calcula sobre los blobs normalizados a LF.
Por eso es reproducible en cualquier máquina y se puede comparar directamente con el repositorio upstream.

## 3. Cómo se identificó el commit upstream

1. Se hizo un clon parcial de upstream, sin blobs, con los commits de `main` desde 2026-06-01 (1787 commits, cabeza `fa67c6d4` del 2026-11-30):
   `git clone --filter=blob:none --no-checkout --shallow-since=2026-06-01 --single-branch --branch main https://github.com/keycloak/keycloak.git`.
2. `huella-fuentes.sh <clon>` recorre esos commits.
   Para cada uno compara `git rev-parse <commit>:<módulo>` con los tres hashes locales.
   **Un solo commit coincide en los tres módulos: `d22c7c58`.**
   Su padre, `764fe21d`, tiene otro `services/src/main`.
   El commit siguiente, `8f79eabc` (2026-11-26 17:50 +0100), cambia 20 archivos de `services/src/main`.
3. Comparación del árbol completo (`git ls-tree -r`, local contra `d22c7c58`).
   Salida: [`diff-copia-local-vs-upstream.txt`](diff-copia-local-vs-upstream.txt).
   - **0 archivos con contenido distinto y 0 archivos que solo existan en la copia local.**
   - **125 archivos de upstream faltan en la copia local.**
     Son dotfiles y carpetas ocultas (`.github/`, `.mvn/`, `.claude/`, `.gitignore`, `.gitattributes`, `.editorconfig`, `.trivy/`, …), los scripts `bin/` (`kc.sh`, `kc.bat`, `kcadm.*`, `kcreg.*`, `federation-sssd-setup.sh`) y un `.jar` de prueba.
     Ninguno pertenece a los módulos bajo prueba.
     Probablemente se perdieron al copiar o al versionar (reglas de ignore del equipo).
     Efecto práctico: sin `.mvn/` no está el wrapper de Maven ni `extensions.xml`, por eso el entorno usa Maven 3.9.11 de la imagen Docker (REQ-01).

Respuesta a "preguntar al equipo: rama/fecha de descarga".
La huella permite afirmar sin depender de la memoria del equipo que la copia corresponde a `main` en `d22c7c58`.
Además es coherente con la fecha del commit del equipo (2026-11-26).
**Pendiente de confirmar por el equipo:** cómo se obtuvo la copia (zip de GitHub o clon).

## 4. Esquema de datos: imagen 26.8.0 frente a changelogs locales

- Se extrajeron los changelogs de `org.keycloak.keycloak-model-jpa-26.8.0.jar`, dentro de la imagen.
  Se compararon con `keycloak/model/jpa/src/main/resources/META-INF/` (`diff --strip-trailing-cr`).
  Salida: [`changelog-diff-imagen-vs-local.txt`](changelog-diff-imagen-vs-local.txt).
  - `jpa-changelog-25.0.0.xml`, `26.0.0.xml` y `26.5.0.xml`: **idénticos**.
  - `jpa-changelog-26.8.0.xml`: difiere solo en precondiciones.
    Son los drops de índices de `OFFLINE_USER_SESSION`, `OFFLINE_CLIENT_SESSION` y `ROOT_AUTH_SESSION`, más `onSqlOutput="TEST"` → `"IGNORE"` en 5 changesets de ORG/IdP.
    `onSqlOutput` solo actúa al **generar un script** (`migration-strategy=manual`).
    No actúa al migrar en vivo, que es lo que hace `kc-schema`.
    Las sentencias DDL de `ORG`/`ORG_DOMAIN` (columnas, NOT NULL, únicos, FKs, default) **son las mismas**.
  - `jpa-changelog-27.0.0.xml` existe solo en local.
    No toca `ORG` ni `ORG_DOMAIN`: crea un índice de `USER_ATTRIBUTE` y tiene 2 custom changes de temas y OIDC.
- El catálogo migrado se verificó contra el contrato de datos de `../CLAUDE.md`: 25/25 expectativas PASS ([`schema-check.txt`](schema-check.txt), REQ-01).
- **Riesgo para REQ-09 §9.**
  Si alguien arrancara un servidor compilado desde la copia local contra este mismo volumen, Liquibase podría reportar checksums distintos para los changesets de 26.8.0 que cambiaron.
  Las suites no lo hacen: solo leen y escriben filas dentro de transacciones.

## 5. Versiones de herramientas e imágenes (todas con tag fijo, ninguna `latest`)

Salida completa: [`versiones-herramientas.txt`](versiones-herramientas.txt).

| Uso | Imagen / herramienta | Versión | Digest |
|---|---|---|---|
| BD (`kc-db`), cliente SQL (`sql-tests`, `schema-check`) | `postgres:17.6-alpine` | PostgreSQL 17.6 / psql 17.6 | `sha256:ef257d85f76e48da1c64832459b59fcaba1a4dac97bf5d7450c77753542eee94` |
| Creación del esquema (`kc-schema`) | `quay.io/keycloak/keycloak:26.8.0` | Keycloak 26.8.0, JVM 21.0.12.1 | `sha256:27b3230fbabb8c9ff3c66c864cf09dcd8a41aca82e5100679d109ef0eeb05741` |
| Lógica y API (`java-tests`) | `maven:3.9.11-eclipse-temurin-21` | Maven 3.9.11, JDK Temurin 21.0.9 (compila con `release 17`, como exige `keycloak/pom.xml`) | `sha256:6fdc855a6ed81d288ca7ca37ac6ff5e9308b612485c0801d70b25a858c83d237` |
| UI (`ui-tests`) | `team-f-delivery1/ui-tests:node-24.22.2-pnpm-11.1.1`, construida desde `node:24.22.2-bookworm-slim` | Node v24.22.2, npm 11.19.1, pnpm 11.1.1 (los de `keycloak/js/pom.xml` y `packageManager`), libssl3 3.0.22-1~deb12u2, libicu72 72.1-3+deb12u1 | base `sha256:01d566e8d94d8c619591d78652babfccd3c6992a3dffa9ed5ab39e11cf6c70e9` |
| Dependencias de test Java | Mockito `mockito-core` / `mockito-junit-jupiter` | 5.21.0 (la misma que gestiona el BOM de Quarkus 3.40.1.2), byte-buddy 1.18.8, JUnit Jupiter 6.1.3 (gestionado) | — |
| vitest (admin-ui) | — | 4.1.11 (del lockfile) | — |
| Anfitrión | Docker Desktop (Windows 11 Pro) | Docker Engine 29.8.2, Compose v5.5.1, 32 CPU, 43.6 GiB asignados | — |
