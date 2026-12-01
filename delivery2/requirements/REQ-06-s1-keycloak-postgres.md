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
- [ ] Suite S1 verde con el sistema intacto; salida por test en `results/`.
- [ ] E1.2 y E1.3 ponen en rojo exactamente los casos previstos; salidas guardadas.
- [ ] Cada test de S1 se vio fallar al menos una vez (tabla test → experimento que lo pone en rojo).

## Bitácora
