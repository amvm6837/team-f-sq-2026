# REQ-05 — Arnés efímero: fixtures, sustitutos, oráculos y aislamiento

## Objetivo
El equivalente Java del `conftest.py` del laboratorio (§3.3): las dependencias reales se crean y destruyen en cada corrida, en una red propia y con puertos aleatorios; el test tiene oráculos independientes de Keycloak.

## Fixtures (alcance por corrida, salvo indicación)
| Fixture | Qué crea | Notas |
|---|---|---|
| Red | `Network` de Testcontainers | Todos los contenedores con alias (`postgres`, `keycloak`, `mailpit`, `toxiproxy`, `idp`) |
| PostgreSQL | Contenedor con tag fijo | Credenciales de prueba generadas/locales al test |
| Toxiproxy | Contenedor + proxies `postgres` y `smtp` | Keycloak se conecta a BD y SMTP **a través** de Toxiproxy, para poder inyectar latencia, corte y caída sin tocar Keycloak |
| Keycloak | Imagen de REQ-00, modo dev/arranque documentado, BD = proxy de Toxiproxy | Espera por salud (`/health/ready` en el puerto de gestión). Log del contenedor guardado en `results/<corrida>/keycloak.log` (lab E4.2: observar cada parte) |
| Mailpit | Contenedor con tag fijo | SMTP en red interna; API REST mapeada para el oráculo |
| IdP | 2.º contenedor Keycloak (misma imagen) solo para S4/B2 | Realm proveedor con cliente OIDC y usuarios |
| Playwright | Navegador por clase de test | Contexto nuevo por test (cookies limpias) |

## Oráculos
- **BD**: conexión JDBC **propia del test**, independiente de Keycloak, contra el puerto mapeado de PostgreSQL (no a través de Toxiproxy, para que una falla inyectada no ciegue al oráculo). Utilidad `query(...)` análoga a la del lab.
- **Correo**: cliente de la API de Mailpit: listar mensajes por destinatario, leer cuerpo/enlace, vaciar buzón.
- **IdP/Keycloak**: API admin de cada servidor (token de admin del realm `master` obtenido por el test).
- **Tiempo**: reloj monotónico del test alrededor de la llamada.

## Aislamiento entre tests (explicarlo en el documento)
- Un **realm nuevo por test** (nombre aleatorio con el ID del caso) creado y borrado por el fixture; los oráculos filtran por `REALM_ID`. Justificación: `ROLLBACK` no aplica porque Keycloak y el oráculo usan conexiones distintas con commit (lab §3.3).
- Buzón de Mailpit vaciado antes de cada test.
- Toxics de Toxiproxy reiniciados antes de cada test (estado "sano" por defecto, como `notify.stub()` del lab).
- Tests que **detienen** una parte (BD, IdP) van al final de su clase o usan su propio contenedor, y lo declaran (lab: "B4 must be the last test of the file").

## Requisitos adicionales
- Toda URL se construye desde el contenedor (`getHost()`, `getMappedPort()`) o desde el alias interno; nada fijo.
- Configuración de Keycloak por variables (BD, hostname no estricto para que el navegador use la URL mapeada, access log HTTP activado para REQ-12).
- Los tiempos de espera del arnés (arranque, waits) son explícitos y registrados.

## Criterios de aceptación
- [x] Un test vacío que usa todos los fixtures arranca y limpia (sin contenedores residuales, sin realms residuales).
- [x] Dos corridas seguidas → mismos veredictos (repetible).
- [x] Experimento **E0.1** (como E1.1 del lab): reemplazar el puerto mapeado del oráculo JDBC por `5432` → los tests fallan por conexión; salida guardada y cambio revertido.

## Bitácora

- **2026-12-01** — Hecho. Arnés en `it/src/test/java/team/f/it/support/` (`Env`, `Db`, `KcAdmin`, `Mailpit`, `Experiments`, `Verdicts`, `Results`) + `scripts/suite.sh <suite> [experimento]`. Keycloak entra a PostgreSQL y a SMTP a través de Toxiproxy `2.12.0` (digest en `results/versiones-herramientas.txt`); el oráculo JDBC va directo. `bash scripts/suite.sh req05` → PASS en 2 corridas (`results/req05/20261201-163206`, `…-163618`), 0 contenedores y 0 realms residuales. E0.1 → ERROR por conexión y **respondió otro PostgreSQL del host** (`results/req05/20261201-163946-E0.1`). Detalle: `../evidence/arnes-REQ-05.md`, `../bitacora/2026-12-01-req05-req06.md`.
