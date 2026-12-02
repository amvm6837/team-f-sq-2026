# REQ-06 — S1: Keycloak ↔ PostgreSQL (K1)

## Objetivo
Verificar K1 desde la API de Keycloak con oráculo en la BD: valores definidos en un lado y usados en el otro, límites que cruzan el conector, codificación, unicidad bajo concurrencia y fallas de la parte/conexión. Equivale al Experimento 1 del laboratorio.

## Casos
D1–D9 de REQ-04 (IDs finales según la tabla de diseño). Driver: cliente HTTP del test sobre la Admin REST (rol de la Admin UI no integrada aún). Oráculo: JDBC independiente.

## Puntos de atención
- **Límite 255/256** (D3/D4): Keycloak no valida longitud (`OrganizationsResource.create`, `JpaOrganizationProvider.create`); solo la BD. El esperado del caso 256 es el del contrato (REQ-03), no "lo que pase". Si se observa 500, es un hallazgo (componentes que pasan solos y fallan juntos).
- **Carrera** (D8): forzar concurrencia real (varias peticiones lanzadas a la vez con barrera); repetir varias veces y reportar la distribución de respuestas. Oráculo: una fila en `ORG`.
- **Falla** (D9): con Toxiproxy (`reset_peer`/latencia) y deteniendo PostgreSQL; medir tiempo de respuesta y estado posterior. Registrar los logs de Keycloak (E4.2 del lab).

## Experimentos (romper a propósito, documentar y revertir)
- **E1.1** Dirección codificada (ya cubierto como E0.1 si se prefiere).
- **E1.2** Estrechar el límite en un solo lado: después de la migración, el fixture aplica `ALTER TABLE org ALTER COLUMN name TYPE varchar(200)` (activado por una variable del arnés). Esperado: solo D3 se pone en rojo.
- **E1.3** Quitar la única defensa: `DROP CONSTRAINT uk_org_name` en la BD efímera → D8 debe ponerse en rojo (dos filas con el mismo nombre).

## Criterios de aceptación
- [x] Suite S1 verde con el sistema intacto; salida por test en `results/`. *(10 PASS + 6 FAIL que son defectos reales H-1…H-3: conservan el esperado del contrato por la regla 7 de "hecho"; repetible en 2 corridas)*
- [x] E1.2 y E1.3 ponen en rojo exactamente los casos previstos; salidas guardadas.
- [x] Cada test de S1 se vio fallar al menos una vez (tabla test → experimento que lo pone en rojo).

## Bitácora

- **2026-12-01** — Hecho con los 15 casos de S1 (D1–D15 de REQ-04, no solo D1–D9). `bash scripts/suite.sh s1` → 10 PASS, 6 FAIL idénticos en 2 corridas (`results/s1/20261201-163320`, `…-163730`). Hallazgos: **H-1** límites de la BD → 500 en vez de 400 (D4, D7, D8, D9); **H-2** carrera → 500 en vez de 409, con 1 fila (D12); **H-3** BD que no responde → la petición se cuelga sin límite (D13). E1.2 → solo D3 en rojo; E1.3 → D12 con filas duplicadas. Experimentos adicionales E1.4–E1.10 hasta ver fallar cada test (D6 solo con E0.1: limitación declarada). Matriz: `results/s1/matriz-experimentos.txt`. Detalle: `../evidence/s1-REQ-06.md`, `../bitacora/2026-12-01-req05-req06.md`.
