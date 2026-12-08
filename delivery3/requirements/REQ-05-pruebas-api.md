# REQ-05 — Pruebas por la API (amplitud)

## Objetivo
Implementar los casos T01–T48, T24b, T24c y T34b de REQ-03, un archivo por funcionalidad, como en el Lab 3 §4.3.

## Criterios de aceptación
- [x] 51 casos, cada uno con `@pytest.mark.fr`, IDs iguales a los de la tabla de diseño.
- [x] Oráculo solo en la frontera: respuesta, lista, buzón y *token*. Nunca la base de datos.
- [x] Corrida de referencia: 50 PASS, 1 FAIL (T24 → H-1, se conserva el esperado del requisito).

## Bitácora
- **2026-12-07** — Hecho. Primera corrida: 48/49 PASS en 4,65 s. T24 se confirmó como defecto real; el diagnóstico está en la bitácora.
