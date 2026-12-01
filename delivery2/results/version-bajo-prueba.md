# Versión bajo prueba — Delivery 2 (REQ-00)

Fecha: 2026-11-30 (America/Bogota). Todo sale de comandos ejecutados; se citan los archivos.

## 1. Sistema bajo prueba

| Dato | Valor | Fuente |
|---|---|---|
| Proyecto | Keycloak `999.0.0-SNAPSHOT` | `keycloak/pom.xml`; `serverinfo.systemInfo.version` en [`imagen-keycloak.txt`](imagen-keycloak.txt) |
| Commit upstream equivalente | `d22c7c587818ecf3517c349e9efa199b24623bbe` | `../../delivery1/results/version-bajo-prueba.md` §3 |
| Enlace | https://github.com/keycloak/keycloak/tree/d22c7c587818ecf3517c349e9efa199b24623bbe | — |
| Huella de fuentes de D1 | `bb37ff478ad2709970b7800ac739e1c545aba231711b1336f4b6094cb89cbac8` | `../../delivery1/results/huella-fuentes.txt` |
| Commit del repo del equipo usado para la copia | `3bd792f5e95372bde055a605d0890370e9abf486` | [`req-00/build-dist.log`](req-00/build-dist.log) |
| **Imagen bajo prueba** | **`team-f/keycloak:999.0.0-SNAPSHOT-d22c7c58`**, id `sha256:737499e34b31642e234b40b4b16b4502717aefc256bbbbbfffee31b48891b328`, 756 936 100 B | [`imagen-keycloak.txt`](imagen-keycloak.txt) |
| Distribución de origen | `keycloak-999.0.0-SNAPSHOT.tar.gz`, sha256 `4cda18df85182a2eeef8cd11993f61ecb7a0df272c6d466367614f401d347938` (174 373 083 B) | [`req-00/build-dist.log`](req-00/build-dist.log) |
| Feature Organizations | `ORGANIZATION enabled=true type=DEFAULT`; `GET /admin/realms/req00/organizations → 200 []` | [`imagen-keycloak.txt`](imagen-keycloak.txt) |

## 2. Cómo se obtuvo la imagen (y en qué difiere de "compilar la carpeta tal cual")

1. **Copia** de `../keycloak` (montado solo lectura) al volumen `team-f-delivery2_kc-build`, sin `target/`, `node_modules/` ni salidas de `js/`.
   La compilación nunca toca la carpeta montada.
2. **Fin de línea**: la copia de Windows tiene CRLF (`core.autocrlf=true`).
   Se devolvieron a LF los 12 560 archivos que git guarda como texto LF.
   Luego se verificó **cada archivo** contra su hash de blob en git: `verificados=13508 distintos_o_faltantes=0 enlaces_omitidos=19`.
   Los 19 enlaces simbólicos están en `docs/` y `testsuite/`, fuera del build.
   Sin este paso el build falló (`/bin/bash: -: invalid option` en `quarkus/dist/check-dev-dependencies.sh`; ver [`req-00/build-dist-intento1-crlf.log`](req-00/build-dist-intento1-crlf.log)).
3. **7 scripts `bin/` restaurados** desde upstream en el mismo commit `d22c7c58`, verificados por hash de blob: `kc.sh`, `kc.bat`, `federation-sssd-setup.sh`, `kcadm.sh/.bat` y `kcreg.sh/.bat`.
   No están en la copia del equipo.
   D1 ya lo había medido: `../../delivery1/results/diff-copia-local-vs-upstream.txt` lista 125 rutas solo-upstream (dotfiles y `bin/`) y 0 con contenido distinto.
   `bin/kc.sh` es el `ENTRYPOINT` de la imagen; sin él no arranca.
4. `mvn -pl quarkus/deployment,quarkus/dist -am -DskipTests install` con la caché Maven exclusiva `team-f-delivery2_m2-kc-build`.
5. Imagen construida **por el arnés** (`it/.../support/KeycloakImage.java`, Testcontainers `ImageFromDockerfile`, nombre fijo, no se borra al salir).
   Usa el `Dockerfile` y el `ubi-null.sh` oficiales de `quarkus/container`, con dos ajustes **en memoria**:
   - LF, por el mismo motivo del paso 2.
   - `FROM ubi9` y `FROM ubi9-micro`, que no tenían tag (= `latest`), fijados a tag + digest (§3).

Lo que esto significa para la validez: el código que corre es el árbol `d22c7c58` byte a byte (pasos 2 y 3). La única diferencia con una imagen oficial es la base UBI, fijada a la fecha del build.

## 3. Imágenes auxiliares (tag fijo + digest)

| Imagen | Digest | Uso |
|---|---|---|
| `registry.access.redhat.com/ubi9:9.9-1796086884` | `sha256:d23de56b875028e6e557a45a635792feecae22f74fe7794dba41198cae0cc16b` | etapa de build de la imagen Keycloak |
| `registry.access.redhat.com/ubi9-micro:9.9-1794478307` | `sha256:dbd325b96bcd432dd42816d31412bdf1dc0fb973b79ed310344bc23c76c068db` | base de runtime de la imagen Keycloak |
| `postgres:17.6-alpine` | `sha256:ef257d85f76e48da1c64832459b59fcaba1a4dac97bf5d7450c77753542eee94` | BD efímera (K1) |
| `axllent/mailpit:v1.33.1` | `sha256:aef2aacc11f075ec0fb6874275ee4a421e688e11a96ebb296134d1735c7761ce` | SMTP sustituto (K3) |
| `testcontainers/ryuk:0.14.0` | `sha256:7c1a8a9a47c780ed0f983770a662f80deb115d95cce3e2daa3d12115b8cd28f0` | limpieza de Testcontainers |
| `maven:3.9.11-eclipse-temurin-21` | `sha256:6fdc855a6ed81d288ca7ca37ac6ff5e9308b612485c0801d70b25a858c83d237` | base del runner `it` |
| Playwright 1.65.1 → Chrome Headless Shell 159.0.8154.6 | (descarga de Playwright, revisión `chromium-headless-shell-1255`) | driver de navegador |
| Toxiproxy | pendiente: se fija en REQ-05 al usarlo por primera vez | — |

Detalle completo: [`versiones-herramientas.txt`](versiones-herramientas.txt).

## 4. Plan B (AWS)

**No se activó.** El build local terminó en 2 min 37 s (segundo intento) y la imagen arranca en unos 21,5 s.
El pico de memoria fue de 3,4 GiB y el disco libre nunca bajó de 765 GB.
