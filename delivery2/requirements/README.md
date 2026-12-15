# Requerimientos — Delivery 2 (Verificación a nivel de integración, Equipo F)

Especificaciones ejecutables por Claude Code, una unidad de trabajo por archivo: objetivo, insumos, tareas, casos o contrato, criterios de aceptación y bitácora. **No contienen código**: describen *qué* debe existir y *cómo se verifica*.

Leer primero `../CLAUDE.md` (reglas, validación de caminos, decisiones D-1…D-5) y los dos PDF de `../docs/`.

## Decisiones que gobiernan todos los REQ (de `../CLAUDE.md`)
| ID | Decisión | Consecuencia en los REQ |
|---|---|---|
| D-1 | Imagen de Keycloak construida **desde la copia local** y desplegada localmente; si no funciona, **el mismo arnés se ejecuta en AWS**, sin puertos fijos | REQ-00 (imagen), REQ-01 (plan B en AWS) |
| D-2 | **Proyecto propio `delivery2/it`** (Maven + Testcontainers), estilo laboratorio, puertos aleatorios | REQ-01, REQ-05 a REQ-10 |
| D-3 | Maven con Testcontainers corre **dentro del contenedor `maven:3.9.11-eclipse-temurin-21` de D1**, con el socket de Docker montado | REQ-01, REQ-11 |
| D-4 | **Mailpit** como servidor SMTP sustituto (oráculo por su API REST) | REQ-05, REQ-07, REQ-10 |
| D-5 | **Playwright** como driver de navegador (invitaciones, registro, broker) | REQ-01, REQ-08, REQ-10 |

## Orden y dependencias
| REQ | Tema | Depende de | Cubre (PDF Delivery 2) | Paso del plan |
|---|---|---|---|---|
| [REQ-00](REQ-00-version-imagen.md) | Versión bajo prueba e imagen local de Keycloak | — | §4.1 sección 2 | 0 |
| [REQ-01](REQ-01-entorno-ejecucion.md) | Entorno: contenedor Maven + Docker + Playwright; plan B AWS | 00 | §3.4 | 0 |
| [REQ-02](REQ-02-estructura-subestructuras.md) | Componentes, conectores y sub-estructuras | — | §3.1 | 1 |
| [REQ-03](REQ-03-estrategia-contratos.md) | Estrategia de integración y contratos K1–K4 | 02 | §3.2 | 2 |
| [REQ-04](REQ-04-diseno-casos.md) | Tabla de diseño de casos | 03 | §3.3 | 3 |
| [REQ-05](REQ-05-arnes-efimero.md) | Arnés efímero: fixtures, oráculos, aislamiento | 01, 04 | §3.4 | 4 |
| [REQ-06](REQ-06-s1-keycloak-postgres.md) | S1: Keycloak ↔ PostgreSQL (K1) | 05 | §3.3, §3.4 | 5 |
| [REQ-07](REQ-07-s3-keycloak-smtp.md) | S3: Keycloak ↔ SMTP/Mailpit (K3) | 06 | §3.3, §3.4 | 6 |
| [REQ-08](REQ-08-s4-keycloak-idp.md) | S4: Keycloak ↔ IdP externo OIDC (K4) | 06 | §3.3, §3.4 | 7 |
| [REQ-09](REQ-09-s2-contrato-admin-api.md) | S2: contrato admin-client ↔ Admin REST (K2), ambos lados | 06 | §3.3 (contract test) | 8 |
| [REQ-10](REQ-10-flujos-negocio.md) | Flujos de negocio B# (principal + error) | 07, 08 | §3.3 (two business flows) | 9 |
| [REQ-11](REQ-11-runner-por-suite.md) | Un comando por suite con veredicto por test | 06–10 | §3.4 | 10 |
| [REQ-12](REQ-12-adecuacion.md) | Cobertura de interacción y detección de defectos | 11 | §3.5 | 11 |
| [REQ-13](REQ-13-documento-final.md) | Documento `team-F-p2` | 00–12 | §4.1, §4.2 | 12 |

REQ-02/03/04 (papel) pueden avanzar en paralelo con REQ-00/01 (entorno). REQ-07, REQ-08 y REQ-09 pueden hacerse en paralelo una vez cerrado REQ-06.

## Cómo usar con Claude Code
- Un REQ por sesión: "Implementa `delivery2/requirements/REQ-06-s1-keycloak-postgres.md`".
- Un REQ solo está **hecho** cuando todos sus criterios de aceptación se verificaron ejecutando y la salida quedó en `delivery2/results/`.
- Al terminar: marcar la casilla en el plan de `../CLAUDE.md` y anotar en la "Bitácora" del REQ fecha, comando y resultado.
- Si un criterio no se puede cumplir, no se finge: se documenta como hallazgo para REQ-13 §8 (Findings).
- **Entrega 1 en curso**: si un REQ necesita algo de `../delivery1/`, se copia; nunca se edita.

## Definición de "hecho" común a todos los REQ
1. El entorno de los tests lo crean los propios tests (Testcontainers), en red propia y **puertos aleatorios**. Ninguna dirección ni puerto escrito a mano (se verifica con búsqueda de `localhost:`, `:8080`, `:5432`, `:1025`, `:8025` fuera de valores *internos* de la red Docker).
2. Cada test tiene ID de caso, oráculo explícito **al otro lado del conector** (o en el conector) y veredicto propio.
3. Cada test se demostró capaz de fallar al menos una vez (falla inyectada → rojo → revertido), con la salida guardada.
4. Ningún resultado reportado proviene de estimación; todo sale de un archivo en `results/`.
5. Dentro de `../keycloak/` solo se añaden archivos de test del lado consumidor (REQ-09) y nada de código de producción, salvo experimentos E#.#/X# que se revierten y quedan registrados.
6. Las suites son repetibles: dos corridas seguidas dan el mismo resultado y no dejan contenedores vivos (`docker ps` al final, con la etiqueta de Testcontainers, vacío).
7. **Un test que destapa un defecto real conserva el esperado del contrato y queda en FAIL**; no se ajusta al comportamiento observado ni se desactiva. Se registra como hallazgo `H-#` (REQ-13 §8) y el runner lo muestra como FAIL anotado (REQ-11).
