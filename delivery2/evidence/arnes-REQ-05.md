# REQ-05 — Arnés efímero: fixtures, sustitutos, oráculos y aislamiento

Equipo F · 2026-12-01 · Alimenta la **sección 6** del documento `team-F-p2` (REQ-13), PDF §3.4.
Código: `../it/src/test/java/team/f/it/support/`. Todo lo afirmado aquí sale de corridas guardadas en `../results/`.

## 1. Qué crea el arnés y cómo se conecta

```
 test ──HTTP (puerto mapeado)──▶ keycloak ──K1──▶ toxiproxy:8666 ──▶ postgres:5432
                                          └─K3──▶ toxiproxy:8667 ──▶ mailpit:1025
 test ──JDBC (puerto mapeado, SIN Toxiproxy)──▶ postgres        oráculo de K1
 test ──HTTP (puerto mapeado)──▶ mailpit:8025 /api/v1           oráculo de K3
 test ──HTTP (puerto mapeado)──▶ idp (2.º Keycloak)             solo S4/B#; se crea al pedirlo
 Playwright/Chromium ──▶ keycloak / idp por sus puertos mapeados
```

| Fixture | Clase | Imagen (tag fijo; digest en `../results/versiones-herramientas.txt`) | Notas |
|---|---|---|---|
| Red | `Env` | — | `Network` propia por entorno; alias `postgres`, `toxiproxy`, `mailpit`, `keycloak`, `idp` |
| PostgreSQL | `Env` | `postgres:17.6-alpine` | Credenciales locales al test (`kc` / `kc-test-only`) |
| Toxiproxy | `Env` | `ghcr.io/shopify/toxiproxy:2.12.0` | Proxies `postgres` (8666→`postgres:5432`) y `smtp` (8667→`mailpit:1025`). Keycloak usa la BD y el SMTP **a través** de ellos. |
| Keycloak | `Env`, `KeycloakImage` | `team-f/keycloak:999.0.0-SNAPSHOT-d22c7c58` (REQ-00) | Arranca con `start` y `KC_DB_URL=jdbc:postgresql://toxiproxy:8666/keycloak`, `KC_HOSTNAME_STRICT=false` y `KC_HTTP_ACCESS_LOG_ENABLED=true`. Espera a `/health/ready` en el puerto de gestión. Su log se guarda en `results/<suite>/<corrida>/keycloak-<entorno>.log`. |
| Mailpit | `Env`, `Mailpit` | `axllent/mailpit:v1.33.1` | SMTP solo en la red interna; la API se mapea para el oráculo |
| IdP | `Env.idp()` | la misma imagen de Keycloak, en `start-dev` con H2 propio | Sustituto del IdP corporativo. Se crea al primer uso (S4/B#). |
| Playwright | en cada test | Playwright 1.65.1 / Chromium | Un navegador por clase y un contexto nuevo por test (cookies limpias) |

**Alcance**: `Env.shared()` es un entorno por corrida, compartido por las clases de test. Lo cierra un *hook* de la JVM y, si la JVM muere, Ryuk.
`Env.isolated(nombre)` crea un entorno propio para tests que dejan una parte en mal estado; hoy lo usan las fallas de K1 (`S1FallasTest`).

**Direcciones**: todas salen de `getHost()` + `getMappedPort()` o de alias internos de la red.
La única dirección "fija" del código es `postgres:5432`/`toxiproxy:8666`, que es **interna** a la red Docker (permitido por la definición de "hecho" §1).

**Tiempos de espera del arnés**: explícitos en `Env` y registrados en `arnes.txt` de cada corrida.
Keycloak tiene un límite de 300 s y tarda unos 22 s en estar listo; los auxiliares tienen 90 s y tardan unos 2 s; el IdP tarda unos 16 s.

## 2. Oráculos

| Oráculo | Clase | Al otro lado de | Independencia |
|---|---|---|---|
| BD | `Db` | K1 | Conexión JDBC propia, una por consulta, con *autocommit*, **directa** al puerto mapeado de PostgreSQL (no pasa por Toxiproxy: una falla inyectada no lo ciega) |
| Correo | `Mailpit` | K3 | API REST: listar, buscar por destinatario, leer el cuerpo, vaciar el buzón |
| Keycloak / IdP | `KcAdmin` | K2 / K4 | Token de admin del realm `master`, renovado a los 30 s (vence a los 60 s) |
| Tiempo | `KcAdmin.Resp.ms` | — | Reloj monotónico (`System.nanoTime`) alrededor de cada llamada. `status = -1` significa que el cliente agotó su espera. |

## 3. Aislamiento entre tests

- **Realm nuevo por test**: `<id del caso>-<8 hex>` (p. ej. `d12-1a2b3c4d`) con `id = nombre`. Se crea en `@BeforeEach` y se borra en `@AfterEach`. Los oráculos filtran por `REALM_ID`, o por el ID o el nombre únicos del caso.
- **Por qué no `ROLLBACK`**: Keycloak y el oráculo usan conexiones distintas, cada una con su *commit* (laboratorio §3.3). Los datos deben ser visibles entre conexiones, así que la limpieza es explícita (borrar el realm).
- **Toxiproxy en estado sano** antes y después de cada test (`Env.resetFaults()`: sin *toxics* y proxies habilitados), como `notify.stub()` del laboratorio.
- **Buzón de Mailpit vaciado** antes de cada test de S3/S4/B# (`Mailpit.deleteAll()`; lo usarán REQ-07 en adelante).
- **Tests que rompen una parte**: van en su propio entorno (`S1FallasTest`) y, dentro de él, el más destructivo va al final (D13, con `@Order`).

## 4. Un comando por suite

```bash
cd delivery2
bash scripts/suite.sh req05            # test del arnés
bash scripts/suite.sh s1               # S1 (REQ-06)
bash scripts/suite.sh s1 E1.2          # S1 con un experimento "romper a propósito"
```

`scripts/suite.sh` hace tres cosas:
1. Ejecuta `docker compose run --rm it mvn -B test -Dgroups=<suite>`.
2. Guarda todo en `results/<suite>/<corrida>[-<experimento>]/`: `mvn.log`, `veredictos.txt` (PASS/FAIL/ERROR por test, escrito por la extensión `Verdicts`), logs de cada contenedor, `arnes.txt` y lo observado.
3. Comprueba **fuera de la JVM** que no quedó ningún contenedor de Testcontainers.

El *exit code* es 0 solo si Maven pasó y la limpieza está vacía. REQ-11 lo generaliza a todas las suites.

## 5. Criterios de aceptación — evidencia

| Criterio | Evidencia | Resultado |
|---|---|---|
| Un test vacío que usa todos los fixtures arranca y limpia | `Req05HarnessTest`. Corridas `../results/req05/20261201-163206/` y `../results/req05/20261201-163618/`. Comprueba que: K1 entra a PostgreSQL **solo** desde la IP de Toxiproxy (`pg_stat_activity`); `resetFaults()` deja los proxies sanos; el realm creado aparece en la BD y desaparece al borrarlo (0 realms residuales); Mailpit está vacío; el IdP emite token; Chromium abre el login. `resumen.txt`: `LIMPIEZA PASS` (0 contenedores). | ✅ |
| Dos corridas seguidas → mismos veredictos | `req05`: PASS y PASS. `s1`: corridas intactas `20261201-163320` y `20261201-163730` con veredictos **idénticos** en los 16 tests (`../results/s1/matriz-experimentos.txt`, columnas intacta-1 e intacta-2) | ✅ |
| **E0.1**: oráculo JDBC con `5432` en lugar del puerto mapeado → los tests fallan por conexión | `../results/req05/20261201-163946-E0.1/` y `../results/s1/20261201-164034-E0.1/`: todos los tests que consultan el oráculo quedan en **ERROR** con `FATAL: password authentication failed for user "kc"`. **Respondió otro PostgreSQL**: un contenedor de otro proyecto publica `0.0.0.0:5432` en esta máquina. Es la segunda variante del E1.1 del laboratorio: el test llegó a la base equivocada. D13/D14 quedan en FAIL porque su oráculo corre dentro de `assertAll`. Revertido: las corridas sin `-Dexperiment` vuelven a usar el puerto mapeado. | ✅ |
