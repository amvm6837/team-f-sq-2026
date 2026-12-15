# REQ-11 — Un comando por suite, con veredicto por test

Equipo F · 2026-12-01 · Alimenta la **sección 6** del documento `team-F-p2` (PDF §3.4: *"A single command per suite must create the environment, run the tests, and report a verdict for each test"*).
Runner: [`../run-tests.ps1`](../run-tests.ps1), copia adaptada de `../../delivery1/run-tests.ps1` (que no se editó).

## 1. Uso

```powershell
cd delivery2
pwsh ./run-tests.ps1                                  # las 6 suites
pwsh ./run-tests.ps1 -Suite s3                        # una suite
powershell -ExecutionPolicy Bypass -File .\run-tests.ps1 -Suite s1,s3     # Windows PowerShell 5.1
pwsh ./run-tests.ps1 -Experiment E3.2 -ExperimentSuite s3                 # inyectar una falla en una suite
```

| Suite | Un comando (`docker compose run --rm …`) | Crea y destruye | Fuente del veredicto |
|---|---|---|---|
| `s1` | `it mvn -B test -Dgroups=s1 …` | Red, PostgreSQL, Toxiproxy, Mailpit, Keycloak (Testcontainers + Ryuk) | XML de Surefire |
| `s3` | `it … -Dgroups=s3` | ídem | XML de Surefire |
| `s4` | `it … -Dgroups=s4` | ídem + IdP + Chromium | XML de Surefire |
| `s2-proveedor` | `it … -Dgroups=s2` | ídem | XML de Surefire |
| `s2-consumidor` | `--profile contract run --rm … ui-contract` (vitest) | nada externo (*stub* del contrato) | JUnit de vitest |
| `flujos` | `it … -Dgroups=flujos` | ídem + IdP + Chromium | XML de Surefire |

Reglas, como en D1:
- El veredicto se lee de los reportes reales. Se usa `usePhrasedTestCaseMethodName`, así que el nombre del caso es el `@DisplayName`, que empieza por el ID.
- Cada test debe empezar por un ID de la tabla de REQ-04, o por una variante suya (`C1b`, `D14[reset_peer]`, `M6[rechaza]`, `C-T.fix`). Sin ID, con un ID desconocido, repetido **dentro de la suite** o con el test omitido → **ERROR**.
- Los IDs se repiten **entre** `s2-proveedor` y `s2-consumidor` a propósito: es la misma interacción del contrato, verificada en cada lado.
- Un FAIL que corresponde a un hallazgo confirmado se anota `[H-#]` y **sigue siendo FAIL**.
- Después de cada suite se comprueba que no quedó ningún contenedor de Testcontainers (espera de hasta 60 s); si queda alguno → ERROR.
- Exit: 0 todo PASS, 1 hay FAIL, 2 hay ERROR. Sin `|| true` ni `echo` como sustituto.
- Salida en `results/<yyyyMMdd-HHmmss>/<suite>/` (log del proceso, reportes, logs de cada contenedor, capturas y trazas de Playwright, `veredictos.txt`) más `resumen.txt`, con copia en `results/latest/`.

## 2. Criterios de aceptación — evidencia

| Criterio | Evidencia | Resultado |
|---|---|---|
| Cada suite corre sola con su comando, crea y destruye su entorno y no deja contenedores | Corrida completa `../results/20261201-190519/`: las 6 suites, cada una con un solo `docker compose run --rm`. Ningún ERROR de contenedores residuales. Cada suite ya se había corrido por separado (REQ-05 a REQ-10). | ✅ |
| Inyectar una falla en una suite → solo esa suite cambia, con el ID exacto, y exit ≠ 0 | [`../results/runner-experimento-E3.2.txt`](../results/runner-experimento-E3.2.txt): `-Experiment E3.2 -ExperimentSuite s3`. El diff de los 71 veredictos contra la corrida base es **solo** `PASS M7 → FAIL M7`; el resto de suites queda idéntico; exit 1. | ✅ |
| Sin Docker → ERROR (no PASS) y exit 2 | [`../results/runner-sin-docker.txt`](../results/runner-sin-docker.txt): `DOCKER_HOST` apuntando a un puerto sin servidor, con **Windows PowerShell 5.1** → s1 y s3 en ERROR "Docker no disponible", exit 2 | ✅ |
| Corrida completa documentada con duración por suite | [`../results/runner-final.txt`](../results/runner-final.txt) | ✅ |

## 3. Corrida completa (`../results/runner-final.txt`)

| Suite | Resultado | Duración |
|---|---|---|
| s1 | FAIL — 10 PASS, 6 FAIL [H-1, H-2, H-3] | 139 s |
| s3 | FAIL — 9 PASS, 1 FAIL [H-4,H-5] | 72 s |
| s4 | FAIL — 5 PASS, 2 FAIL [H-6, H-7] | 130 s |
| s2-proveedor | **PASS** — 16/16 | 67 s |
| s2-consumidor | FAIL — 16 PASS, 1 FAIL [H-8] | 17 s |
| flujos | FAIL — 3 PASS, 2 FAIL [H-9] | 83 s |
| **Global** | **FAIL — 71 veredictos: 59 PASS, 12 FAIL, 0 ERROR — exit 1** | **508 s** |

Los 12 FAIL son **todos** hallazgos confirmados (H-1 a H-9) y conservan el esperado del contrato.

## 4. Errores que el propio runner detectó durante su puesta a punto (el runner funcionando)

| Corrida | Qué marcó | Causa y corrección |
|---|---|---|
| `../results/20261201-182935/`, `…-183806/` | `s2-proveedor` = ERROR: 16 tests **sin ID** | JUnit 6 entrecomilla los argumentos de texto en el nombre (`"C1" "listar…"`). Se corrigió el test (`quoteTextArguments = false`), no la regla del runner. |
| `../results/20261201-184724/`, `…-185601/` | `s2-proveedor` = ERROR: **IDs duplicados** | La regla de unicidad era global y C1…A3 existen en los dos lados del contrato. Se acotó a "único dentro de la suite" y se documentó por qué. |
| `../results/20261201-182921/` | ERROR, exit 2 (prueba sin Docker) | Esperado. Antes se corrigió que `powershell -File` entregaba `-Suite s1,s3` como un solo texto. |
