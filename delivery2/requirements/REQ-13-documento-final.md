# REQ-13 — Documento entregable `team-F-p2`

## Objetivo
Un documento con las 8 secciones del PDF §4.1, en español (`evidence/team-F-p2-es.md` como fuente) exportado a PDF `team-F-p2` (§4.2). Lecciones de D1: explicar objetivo y alcance, mostrar el comando real y la evidencia de ejecución, y que todo número salga de `results/`.

## Secciones y fuentes
| # | Sección | Fuente |
|---|---|---|
| 1 | Equipo: letra F y nombres completos | Equipo |
| 2 | Sistema: Keycloak, descripción breve, URL del repo con la versión bajo prueba (commit `d22c7c58`) e imagen construida | REQ-00 |
| 3 | Estructura y sub-estructuras (diagrama, tabla de conectores, selección por riesgo, residuales) | REQ-02 |
| 4 | Estrategia y contratos (con fuente por cláusula y [Suposición]) | REQ-03 |
| 5 | Diseño de casos (tabla completa) | REQ-04 |
| 6 | Entorno, implementación y ejecución: herramientas y versiones, comando por suite, cómo se aíslan los datos, evidencia (resumen del runner, extractos de salida, capturas) | REQ-01, 05, 11 |
| 7 | Adecuación: cobertura de interacción y detección de defectos, con análisis | REQ-12 |
| 8 | Hallazgos: defectos (partes y conector, esperado vs. observado), problemas en los contratos, interacciones difíciles de verificar y por qué (p. ej. dos canales de OIDC, puertos fijos del framework oficial, plan B si se usó) | REQ-06 a REQ-12 |

Al inicio: **objetivo y alcance** de la verificación de integración (qué es objeto de prueba y qué queda fuera: pruebas de componente, E2E solo por la interfaz externa, atributos de calidad).

## Criterios de aceptación
- [x] Cada ID de test citado aparece en el resumen del runner final y viceversa (cruce automatizado o manual documentado). *(`scripts/documento.py` → `results/req-13/trazabilidad.txt`: 47 casos, 71 veredictos, 0 huérfanos en ambas direcciones.)*
- [x] Ninguna cifra sin archivo de `results/` que la respalde. *(Cifras de la corrida de referencia `results/20261201-193625/`; cada sección cita su fuente.)*
- [x] Respuesta breve a las preguntas del laboratorio que apliquen a Keycloak (fuente única de verdad del límite, por qué contrato vs. virtualización, por qué B1/B2 no son de sistema). *(§8.4 del documento.)*
- [ ] PDF `team-F-p2.pdf` generado y revisado visualmente (tablas legibles, diagrama visible). *(Generado: 26 páginas. Se revisó el HTML que se imprime; falta una hojeada final al PDF.)*
- [x] URL y commit del repositorio del equipo con la entrega. *(§2: `amvm6837/team-f-sq-2026`, rama `feat-entrega_2`, commit `e513f9b5` del código y las evidencias.)*

## Bitácora

2026-12-03 · Documento fuente `evidence/team-F-p2-es.md` (8 secciones + §0 objetivo y alcance).
- `python -I scripts/documento.py` rellena las tablas desde `evidence/*.md`, `results/cobertura-final.md` y `results/20261201-193625/resumen.txt`, y cruza IDs: `resultado=OK` (`results/req-13/trazabilidad.txt`).
- `python -I scripts/generar-pdf.py` (copia adaptada del generador de D1) → `team-F-p2.pdf`, 26 páginas. `CONSERVAR_HTML=1` deja el HTML para revisarlo.
- Pendiente: nombres completos de los integrantes (§1) y hojear el PDF final.
