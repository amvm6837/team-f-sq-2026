# REQ-04 — Entorno de las pruebas (`conftest.py`)

## Objetivo
Replicar Lab 3 §4.2: criterio de entrada (INCONCLUSO ≠ FAIL), clientes del sistema como los usa un actor, datos únicos y matriz de trazabilidad.

## Tareas
1. `system_available`: de sesión y `autouse`; si fallan el realm o el buzón, skip con `INCONCLUSIVE: …`.
2. `Api` (Admin REST + `can_login` por el cliente `sq-login`), `Mailbox` (Mailpit por destinatario, esperando una condición), `browser`.
3. `unique()`, `unique_domain()`.
4. Marcador `fr`, sección `traceability` en la terminal, y `veredictos.txt/json` y `trazabilidad.txt` en `results/<corrida>/`.
5. Runner en contenedor (`../docker/system-tests/Dockerfile`).

## Criterios de aceptación
- [x] E1.1: 57 INCONCLUSO y 0 FAIL con Keycloak detenido; exit 3.
- [x] La matriz se genera sola en cada corrida.

## Bitácora
- **2026-12-07** — Hecho. Se mejoró el motivo de falla para que incluya archivo:línea (`pages.py:265 …`).
