# REQ-09 — Un comando para correr las pruebas, con evidencia

## Objetivo
Un comando que corra la suite contra el sistema desplegado y deje la evidencia, con un *exit code* que distinga FAIL de INCONCLUSO.

## Criterios de aceptación
- [x] `bash scripts/run-system-tests.sh [--label X] [args de pytest]` → `results/<fecha>[-X]/` con `pytest.log`, `veredictos.*`, `trazabilidad.txt` y `entorno.txt`.
- [x] Exit 0 todo PASS · 1 algún FAIL · 3 todo INCONCLUSO (E1.1).

## Bitácora
- **2026-12-07** — Hecho.
