# REQ-03 — Diseño de casos de prueba

## Objetivo
Derivar los casos desde los requisitos (no desde lo observado). Deben cubrir los cursos principal y de excepción, usar al menos una de las técnicas pedidas y armar **dos escenarios que encadenen funcionalidades** (PDF §3.2).

## Tareas
1. Modelos: estados de la membresía; tablas de decisión de autenticación y de borrado.
2. Tabla con ID, funcionalidad, FR, técnica, curso, entradas y esperado.
3. Justificar la proporción entre casos de API y escenarios de UI (Lab 3 §5).

## Criterios de aceptación
- [x] PE, VL, TE y TD usadas; 51 casos de API y 6 escenarios de UI; U3 (F4→F3) y U4 (F3→F5→F6) encadenados.
- [x] El esperado de cada caso cita un FR; las suposiciones se fijaron antes de ejecutar.
- [x] Evidencia: `../evidence/diseno-casos-REQ-03.md`.

## Bitácora
- **2026-12-07** — Hecho. Durante la ejecución se agregaron T24b/T24c, para aislar H-1 y evitar la ambigüedad PR-2, y U6, porque U3 exigía de más que el campo email fuera de solo lectura; FR-12 pide "obligado", no "bloqueado".
