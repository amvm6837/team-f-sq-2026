# REQ-06 — Escenarios de extremo a extremo por la UI (Selenium + Page Object)

## Objetivo
Automatizar los escenarios por la UI con Selenium, con un **Page Object** y **esperas sobre condiciones observables**, no tiempos fijos (PDF §3.3; Lab 3 §5).

## Tareas
1. `pages.py`: `AdminConsole`, `OrganizationsPage`, `OrganizationPage`, `RealmLogin` y `InvitationLink`. Los selectores se confirman con un sondeo contra el sistema desplegado.
2. `test_ui_scenarios.py`: U1–U6.

## Criterios de aceptación
- [x] Ningún selector en los tests; ninguna espera fija (`_settle` concentra las esperas sobre el sistema).
- [x] 6/6 PASS y estables (3 corridas seguidas tras corregir la intermitencia).
- [x] Captura `.png` por escenario fallido.

## Bitácora
- **2026-12-07** — Hecho. 4 problemas del Page Object corregidos (sesión viva, marca *Disabled*, `/account` en el `redirect_uri`, tabla que se re-renderiza). Ninguno era del sistema.
