# REQ-11 — Un comando por suite, con veredicto por test

## Objetivo
PDF §3.4: "A single command per suite must create the environment, run the tests, and report a verdict for each test." Se reutiliza la disciplina del runner de D1 (`../../delivery1/run-tests.ps1`, copiado y adaptado, nunca editado).

## Suites
| Suite | Contenido | Dónde corre | Fuente del veredicto |
|---|---|---|---|
| `s1` | REQ-06 (D#) | `it` (Maven, filtro por etiqueta JUnit) | XML de Surefire |
| `s3` | REQ-07 (M#) | `it` | XML de Surefire |
| `s4` | REQ-08 (I#) | `it` | XML de Surefire |
| `s2-proveedor` | REQ-09 (C#, A#) | `it` | XML de Surefire |
| `s2-consumidor` | REQ-09 (C#, C-T) | `ui-contract` (vitest) | Reporte JUnit de vitest |
| `flujos` | REQ-10 (B#) | `it` | XML de Surefire |

## Requisitos
1. `delivery2/run-tests.ps1 -Suite <una o varias|todas>` (funciona en PowerShell 7 y Windows PowerShell 5.1, como D1). Cada suite es **un** `docker compose run --rm …` que crea el entorno (Testcontainers), ejecuta y destruye.
2. Línea normalizada por test: `PASS|FAIL|ERROR <ID> <descripción>`, tomada de los reportes reales; IDs únicos y presentes en la tabla de REQ-04.
3. Códigos de salida como D1: 0 todo PASS; 1 hay FAIL; 2 hay ERROR (entorno no creado, reporte ausente, test sin ID o *skipped*). Sin `|| true`, sin `echo` como sustituto.
4. Un FAIL que corresponde a un **hallazgo confirmado** sigue siendo FAIL; el resumen puede anotar `[H-#]` junto al ID, pero no lo convierte en PASS.
5. Salida en `delivery2/results/<yyyyMMdd-HHmmss>/`: logs crudos, reportes, logs de contenedores (Keycloak, IdP, Mailpit), *traces* de Playwright, `resumen.txt`; copia en `results/latest/`.

## Criterios de aceptación
- [x] Cada suite corre sola con su comando, crea y destruye su entorno, y no deja contenedores.
- [x] Inyectando una falla en una suite (uno de los experimentos E#.#), solo esa suite sale FAIL con el ID exacto y exit ≠ 0.
- [x] Sin Docker disponible → ERROR (no PASS) y exit 2.
- [x] Corrida completa documentada en `results/runner-final.txt` con duración por suite.

## Bitácora

- **2026-12-01** — Hecho. `delivery2/run-tests.ps1` (copia adaptada del de D1; PowerShell 7 y 5.1). Corrida completa `results/20261201-190519` → 71 veredictos: 59 PASS, 12 FAIL (todos `[H-#]`), 0 ERROR, exit 1, 508 s (`results/runner-final.txt`). E3.2 solo en s3 → el único cambio es `PASS M7 → FAIL M7` (`results/runner-experimento-E3.2.txt`). Sin Docker → ERROR, exit 2 (`results/runner-sin-docker.txt`). El runner detectó, mientras se ponía a punto, nombres de test sin ID (comillas de JUnit 6) y una regla de duplicados demasiado global; ambos se corrigieron en la fuente. Detalle: `../evidence/runner-REQ-11.md`, `../bitacora/2026-12-01-req10-req11.md`.
