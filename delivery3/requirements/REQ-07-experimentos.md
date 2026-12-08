# REQ-07 — Experimentos "romper a propósito"

## Objetivo
Reproducir E1.1, E1.2, E1.3, E2.1, E2.2 y E2.3 del laboratorio, adaptados a Keycloak, y documentar qué detecta cada capa.

## Tareas
1. `../scripts/experimento.sh <ID>`: aplica, corre, revierte.
2. E1.2: imagen derivada con **una** clase mutada (`../experiments/e1.2/`), sin tocar `../keycloak`.
3. Verificar después que todo se revirtió (dos corridas completas iguales a la referencia).

## Criterios de aceptación
- [x] Los 7 experimentos (E2.2 en dos variantes) ejecutados, con su carpeta en `results/`.
- [x] Revertidos: `…-190731` y `…-190803` idénticas a la referencia.
- [x] Evidencia: `../evidence/experimentos-REQ-07.md`.

## Bitácora
- **2026-12-07** — Hecho.
  - `registrationAllowed=false` se descartó como E2.1 porque no rompe nada (→ X17).
  - E2.3: se verificó aparte que el cambio tuvo efecto (`vigencia-verificada.txt`).
