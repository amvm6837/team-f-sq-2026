# Requerimientos — Delivery 4 (Verificación no funcional, Equipo F)

Historias agrupadas **por persona**: cada archivo tiene un solo dueño. Leer primero `../CLAUDE.md` y los dos PDF de `../docs/`.

| REQ | Tema | Dueño | Depende de | Cubre (PDF Delivery 4) |
|---|---|---|---|---|
| [REQ-00](REQ-00-base-comun.md) | Base común | Juan | — | §3.3 |
| [REQ-01](REQ-01-jeyson.md) | HU-1 performance, HU-2 escalabilidad | Jeyson | 00 | §3.1–3.4 |
| [REQ-02](REQ-02-diana.md) | HU-3 seguridad | Diana | 00 | §3.1–3.4 |
| [REQ-03](REQ-03-juan.md) | HU-4 deployabilidad, HU-5 integrabilidad, HU-6 modificabilidad | Juan | 00 (HU-6 puede empezar ya) | §3.1–3.4 |
| [REQ-04](REQ-04-regresion-cruzada.md) | Regresión cruzada | Todos | 01–03 | §3.4 |
| [REQ-05](REQ-05-documento-final.md) | Documento `team-F-p4` | Juan | 01–04 | §4 |

`HU-N` es la historia del escenario `QS-N`. El avance se lleva en el tablero de `../README.md`.

## Definición de "hecho" de una historia
1. El escenario tiene sus **seis elementos** explícitos. Sin ellos no se empieza.
2. Umbral aprobado por el responsable **antes** de la primera corrida, con su fuente o **[Suposición]**.
3. Un comando corre la prueba, guarda `results/qs-N/<fecha>/` y sale con 0 PASS · 1 FAIL · 3 INCONCLUSO.
4. ≥ 3 repeticiones con datos reiniciados. En los ensayos de cambio (QS-5 y QS-6), en su lugar, la tabla completa de medidas del cambio.
5. Si falla: diagnóstico, táctica (categoría, patrón, costo) y segunda verificación. Si pasa: una variación que lo lleve a su límite.
6. `evidence/qs-N.md` escrito con escenario, diseño, comando, resultados, diagnóstico, táctica, costo y limitaciones. Así REQ-05 solo integra.
