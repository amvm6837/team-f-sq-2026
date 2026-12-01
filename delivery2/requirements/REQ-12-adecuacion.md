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
- [ ] Matrices de cobertura generadas con un script desde los logs/estadísticas de la corrida final (script y salida en `results/`).
- [ ] ≥3 defectos con tabla defecto → tests que lo detectan; los no detectados tienen su refuerzo y la nueva corrida.
- [ ] Análisis escrito: qué no puede mostrar cada sub-estructura (tabla de cierre del lab §8).

## Entregable
`evidence/adecuacion-REQ-12.md` → sección 7 del documento.

## Bitácora
