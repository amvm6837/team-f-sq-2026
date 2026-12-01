# REQ-06 — Un solo comando que ejecuta todo y reporta un veredicto por test

## Objetivo
Cumplir §3.5: "A single command … must run all the suites, one per tier, and report a verdict for each test". Y corregir la causa raíz del fracaso: el runner anterior simulaba los tiers con `echo` y siempre salía verde.

## Requisitos
1. **Punto de entrada único** que funcione desde PowerShell en Windows (y, opcionalmente, desde bash). Ejemplo de forma: un script en `delivery1/` o un servicio o perfil de Compose. Documentarlo en `delivery1/README.md`.
2. Ejecuta, en orden: datos (REQ-02), lógica y API (REQ-03/04), UI (REQ-05). Cada tier en su servicio de REQ-01.
3. **Veredicto por test** con un formato normalizado (`PASS|FAIL|ERROR <ID> <descripción>`), construido a partir de los reportes reales: salida SQL, XML de Surefire y reporter JUnit de vitest. Nunca a partir de "se imprimió algo".
4. Resumen por tier (pasados, fallidos, errores) y resumen global.
5. **Propaga los códigos de salida reales.** Si cualquier test falla o un tier no llega a ejecutarse, el comando termina con un código distinto de 0 y el tier se marca FAIL o ERROR. Prohibido `|| true`, `echo` como sustituto de un tier, o heurísticas por texto.
6. Guarda todo en `delivery1/results/<fecha-hora>/`: logs crudos, reportes XML y el resumen. Un `results/latest` (o copia) apunta a la última corrida.
7. Opción para ejecutar un solo tier (útil en la sustentación).

## Se elimina
`tests/run-all-tests.sh` y `tests/sql/run-sql-tests.sh` de la entrega anterior.

## Criterios de aceptación
- [x] Con el código intacto: todos los tests en PASS, código de salida 0, resumen en `results/`. `pwsh ./run-tests.ps1` → **114/114 PASS**, exit 0 (`results/runner-final.txt`, `results/latest/resumen.txt`). También corre en Windows PowerShell 5.1.
- [x] Inyectando una falla en un tier a la vez: ese tier aparece en FAIL, el test exacto aparece en FAIL y el código de salida es distinto de 0. Se verifica para los cuatro tiers. R-1 datos (DT-1.1), R-2 lógica (DT-3.6/3.7/3.10/3.11/3.12/3.16), R-3 API (DT-4.2/4.3) y R-4 UI (EX-6.2): en cada caso solo ese tier en FAIL y exit 1 (`results/runner-fallas-inyectadas.txt`; R-2/R-3 repetidos tras corregir el runner en `results/runner-fallas-inyectadas-v2.txt`).
- [x] Si se apaga `kc-db` antes de correr: el tier de datos da ERROR (no PASS) y el código de salida es distinto de 0. R-5: datos=ERROR ("could not translate host name kc-db"), los demás tiers PASS, exit 2.
- [x] Cada ID de test del documento (REQ-09) aparece exactamente una vez en el resumen. El runner verifica la unicidad y marca ERROR ante un ID duplicado; en la corrida final hay 114 IDs distintos y 0 `SIN-ID`. **El cruce con la tabla final del documento se repite en REQ-09**, porque el documento todavía no está reescrito.

## Bitácora
- 2026-11-30 · **Diseño.** `delivery1/run-tests.ps1`, solo ASCII para que también funcione en Windows PowerShell 5.1. Opción `-Tier todos|datos|logica|api|ui`.
  Veredictos tomados solo de reportes reales:
  - datos: líneas `PASS|FAIL <ID>` del oráculo SQL;
  - lógica y API: XML de Surefire. `run-java.sh` borra antes los XML viejos, para que un reporte anterior nunca cuente;
  - UI: JUnit de vitest (`--reporter=junit --outputFile.junit=/results/<corrida>/ui-junit.xml`).

  Reglas: PASS solo con exit 0, al menos un veredicto y ningún FAIL/ERROR. Un test *skipped* cuenta como ERROR.
  Códigos de salida: 0 todo PASS, 1 hay FAIL, 2 hay ERROR.
  `sql-tests` corre con `--no-deps`, así que el runner no arranca la BD por su cuenta.
  Guarda logs, `surefire/`, `ui-junit.xml` y `resumen.txt` en `results/<yyyyMMdd-HHmmss>/`, y copia todo a `results/latest/`.
- 2026-11-30 · Se eliminó `tests/run-all-tests.sh` (`git rm`). `tests/sql/run-sql-tests.sh` ya se había eliminado en REQ-02.
  `docker-compose.yml` monta `./results:/results` en `java-tests` y `ui-tests`.
- 2026-11-30 · `pwsh ./run-tests.ps1` con el código intacto → 105/105 PASS, exit 0. Con `powershell.exe` 5.1 y `-Tier ui,datos` → 49/49, exit 0.
- 2026-11-30 · `bash delivery1/scripts/verificar-runner.sh` (R-1…R-5) → los 4 tiers se detectan y `kc-db` apagada da ERROR.
  **Defecto del runner encontrado:** lógica y API comparten una corrida de Maven, así que con una falla solo en lógica el tier API sano salía ERROR ("exit 1 sin FAIL que lo explique").
  Se corrigió: en la corrida Java compartida, el exit lo explican los FAIL del otro tier.
  Se repitieron R-2 y R-3 (`results/runner-fallas-inyectadas-v2.txt`): API=PASS con la nota "exit Maven 1 explicado por FAIL del otro tier Java".
- 2026-11-30 · Corrida final, después de REQ-07 → **114/114 PASS**: datos 42, lógica 25, API 35, UI 12. Exit 0 (`results/runner-final.txt`, `results/20261130-201951/`, `results/latest/`).
