# REQ-01 — Despliegue con un solo comando y control de los datos de prueba

## Objetivo
Desplegar el sistema completo, como operaría, con **un comando**, y explicar cómo se controlan los datos de prueba (PDF §3.3; Lab 3 §3.1).

## Insumos
REQ-00; el `docker-compose.yml` del Apéndice del Lab 3 (modelo).

## Tareas
1. `../docker-compose.yml`:
   - `keycloak` en modo `start` sobre PostgreSQL;
   - `mailpit` como SMTP externo y punto de observación;
   - nombre de proyecto propio (`team-f-delivery3`), puertos del host configurables (`KC_PORT`, `MAILPIT_PORT`) y sin tocar D1/D2;
   - *healthchecks* que signifiquen "listo para probar".
2. Realm base versionado `../deploy/realm/team-f-realm.json`, importado al arrancar.
3. Documentar la frontera (entrada, observación, interno), las diferencias con producción y el control de datos.

## Criterios de aceptación
- [x] `docker compose up -d --wait` deja los 3 servicios `healthy` desde cero (`results/referencia/despliegue.log`: 31 s).
- [x] "Listo" incluye el realm de pruebas (no solo `/health/ready`).
- [x] Datos: el realm se importa, `down -v` resetea, los datos son únicos por test y los oráculos se filtran por identidad.
- [x] Evidencia: `../evidence/despliegue-REQ-01.md`.

## Bitácora
- **2026-12-07** — Hecho. Hallazgo: `/health/ready` da UP **antes** de importar el realm → 57 INCONCLUSO en la primera corrida limpia (`results/20261207-191047-arranque-inconcluso`). El *healthcheck* pasó a `GET /realms/team-f` → 200.
