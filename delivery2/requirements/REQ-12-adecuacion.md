# REQ-12 — Adecuación: cobertura de interacción y detección de defectos (PDF §3.5)

## Objetivo
Medir qué interacciones se ejercitaron (no cobertura de código) y comprobar que las pruebas detectan defectos inyectados **en las interacciones**. No hay umbral mínimo: se evalúa el análisis.

## Cobertura de interacción — a partir de evidencia de la corrida, no a mano
- **K2 (operaciones de interfaz)**: lista de operaciones de `organizations.ts` (denominador) vs. peticiones observadas en el **access log HTTP de Keycloak** de la corrida final (numerador), por método + plantilla de ruta + código de respuesta. Reportar las no ejercitadas.
- **K1 (tablas)**: inserciones/actualizaciones/borrados por tabla (`ORG`, `ORG_DOMAIN`, `ORG_INVITATION`, `USER_GROUP_MEMBERSHIP`, `KEYCLOAK_GROUP`, `USER_ENTITY`, `FEDERATED_IDENTITY`) leídos de las estadísticas de PostgreSQL al final de cada suite.
- **K3**: correos recibidos por tipo de plantilla (invitación a registro / a usuario existente) según Mailpit.
- **K4**: endpoints del IdP invocados (log del contenedor `idp`) por canal.
- **Flujos**: B# ejecutados vs. flujos identificados en REQ-02.
- Matriz final conector × aspecto (conectividad, interfaz, datos/límite, error, tiempo, contrato) con IDs de test en cada celda y huecos explicados.

## Detección de defectos (≥3, en las interacciones)
| ID | Defecto inyectado | Lado | Cómo se inyecta |
|---|---|---|---|
| X1 | Renombrar un campo (p. ej. `client_id` → `clientId` en `keyTransform` del cliente, o `alias` en el contrato) | Consumidor | Copia temporal del archivo / contrato |
| X2 | Cambiar un formato (dominios enviados como lista de strings en vez de objetos) | Consumidor/contrato | Interacción del contrato modificada |
| X3 | Estrechar un límite en un solo lado (`ORG.NAME` a `varchar(200)` en la BD efímera) | BD | Variable del arnés (E1.2) |
| X4 | Timeout SMTP del realm alto (parte lenta sin defensa) | Configuración de K3 | Fixture (E3.2) |
| X5 | Broker con `tokenUrl` por la dirección equivocada | Configuración de K4 | Fixture (E4.2) |
Para cada uno: qué tests lo detectaron (IDs, salida). **Si alguno no se detecta, fortalecer los tests** (nueva regla de contrato, nuevo oráculo) y volver a correr, documentando antes/después.

## Criterios de aceptación
- [x] Matrices de cobertura generadas con un script desde los logs/estadísticas de la corrida final (script y salida en `results/`).
- [x] ≥3 defectos con tabla defecto → tests que lo detectan; los no detectados tienen su refuerzo y la nueva corrida.
- [x] Análisis escrito: qué no puede mostrar cada sub-estructura (tabla de cierre del lab §8).

## Entregable
`evidence/adecuacion-REQ-12.md` → sección 7 del documento.

## Bitácora

- **2026-12-01** — Hecho. Cobertura generada por `scripts/cobertura.py` desde la corrida `results/20261201-193625` (todas las suites, 59 PASS / 12 FAIL [H-#] / 0 ERROR) → `results/cobertura-final.md`. K2: 14/22 operaciones del cliente, con sus códigos. K1: todas las tablas de la interfaz con escrituras (vía `pg_stat_user_tables`). K3: 3 plantillas. K4: los dos canales y todos los endpoints del broker. 3 flujos no cubiertos y huecos de la matriz explicados. Defectos: X1a (E2.3 → C5), X1b (E2.1 → C1b, C4), X2 (E2.4 nuevo → C1b, C4; el proveedor acepta strings en la entrada → O-3), X3 (E1.2 → D3), X4 (E3.2 → M7), X5 (E4.2: **no detectado** por conectividad/interfaz → **refuerzo**: oráculo de canal en I2 sobre el *access log* del IdP → I2 en FAIL con X5). Detalle: `../evidence/adecuacion-REQ-12.md`, `../bitacora/2026-12-01-req12.md`.
