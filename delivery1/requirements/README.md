# Requerimientos de reparación — Delivery 1 (Equipo F)

Especificaciones ejecutables por Claude Code. Cada archivo `REQ-XX` es una unidad de trabajo independiente con objetivo, insumos, tareas, criterios de aceptación y entregables. **No contienen código**: describen *qué* debe existir y *cómo se verifica*.

Leer primero `../CLAUDE.md` (reglas, diagnóstico, ubicación de componentes) y los dos PDF de `../docs/`.

## Orden y dependencias
| REQ | Tema | Depende de | Cubre (PDF Delivery 1) |
|---|---|---|---|
| [REQ-00](REQ-00-version-bajo-prueba.md) | Versión bajo prueba | — | §4.1 sección 2 |
| [REQ-01](REQ-01-entorno-ejecucion.md) | Entorno Docker por tier | 00 | §3.5 |
| [REQ-02](REQ-02-datos-sql.md) | Tier de datos (ORG, ORG_DOMAIN) | 01 | §3.1–3.5 |
| [REQ-03](REQ-03-logica-validator.md) | Lógica: OrganizationMemberValidator | 01 | §3.1–3.5 |
| [REQ-04](REQ-04-api-resources.md) | API: OrganizationResource / OrganizationsResource | 01 | §3.1–3.5 |
| [REQ-05](REQ-05-ui-detailorganization.md) | UI: DetailOrganization | 01 | §3.1–3.5 |
| [REQ-06](REQ-06-runner-unico.md) | Comando único con veredicto por test | 02–05 | §3.5 |
| [REQ-07](REQ-07-adecuacion.md) | Cobertura y mutación reales | 06 | §3.6 |
| [REQ-08](REQ-08-experimentos-falla.md) | Experimentos de inyección de fallas | 06 | Lab 1 (E1.x–E3.x), sustentación |
| [REQ-09](REQ-09-documento-final.md) | Documento entregable | 00–08 | §4.1 secciones 1–9, §4.2 |

REQ-02 a REQ-05 pueden hacerse en paralelo una vez exista REQ-01.

## Cómo usar con Claude Code
- Un REQ por sesión: "Implementa `delivery1/requirements/REQ-03-logica-validator.md`".
- Un REQ solo está **hecho** cuando todos sus criterios de aceptación se verificaron ejecutando, y la salida quedó en `delivery1/results/`.
- Al terminar, marcar la casilla en el plan de `../CLAUDE.md` y anotar en la sección "Bitácora" del REQ: fecha, comando ejecutado y resultado.
- Si un criterio no se puede cumplir (p. ej. la herramienta no soporta algo), no se finge: se documenta como hallazgo para REQ-09 §9.

## Definición de "hecho" común a todos los REQ
1. Los tests compilan y se ejecutan con el comando documentado.
2. Cada test tiene ID de caso, oráculo explícito y veredicto propio.
3. Para cada test se demostró al menos una vez que puede fallar (falla inyectada → rojo → revertido).
4. Ningún resultado reportado proviene de estimación; todo sale de un archivo en `results/`.
5. Cambios fuera de `delivery1/` dentro de `keycloak/` se limitan a: archivos de test, dependencias/plugins de test en `pom.xml`/`package.json`. **Nunca código de producción** (salvo en los experimentos de REQ-08, que se revierten).
