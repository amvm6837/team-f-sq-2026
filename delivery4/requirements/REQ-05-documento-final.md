# REQ-05 — Documento `team-F-p4` · Dueño: Juan

## Objetivo
Un documento con las 7 secciones del PDF §4.1, entregado como `team-F-p4.pdf` por Classroom antes del **viernes 18-dic-2026, 23:59**. Lo sube una sola persona.

## De dónde sale cada sección
| Sección | Fuente |
|---|---|
| 1. Equipo | Nombres completos, como en D3 §1 |
| 2. Sistema | D3 §2; URL del repositorio y versión bajo prueba |
| 3. Escenarios | Las seis tablas de REQ-01 a REQ-03, con sus **seis elementos** y su riesgo |
| 4. Diseño | `evidence/qs-N.md` |
| 5. Implementación y ejecución | `evidence/qs-N.md` y `entorno.txt` |
| 6. Tácticas y segunda verificación | Tabla con escenario, primer veredicto, diagnóstico, táctica, veredicto después y costo; más la matriz de REQ-04 |
| 7. Hallazgos y limitaciones | Defectos, y conclusiones que no valdrían en producción, con la razón |

## Tareas
1. Integrar en `../evidence/team-F-p4-es.md` y generar el PDF con una copia del script y el formato de D3.
2. El PDF se explica solo: la evidencia va como enlaces a GitHub, sin rutas internas ni ID sin explicar.

## Criterios de aceptación
- [x] Los seis escenarios tienen los seis elementos, el umbral y su fuente. El que no los tenga no se publica.
- [x] Toda cifra enlaza a su corrida.
- [x] Cada responsable revisó sus secciones. *(16-dic: Jeyson y Diana, sin cambios)*
- [ ] Entregado en Classroom.

## Bitácora
- **2026-12-16** — Borrador completo: `evidence/team-F-p4-es.md` → `scripts/generar-pdf.py` (copia del de D3) → `team-F-p4.pdf`, 12 páginas con portada (límite: 15). Tablas de apoyo en anexos: A *knee point*, B corridas de desarrollo, C triage de seguridad y sondas de costo. Los 69 enlaces a `results/` existen en la rama. Falta: la entrega.
- **2026-12-16** — Jeyson (QS-1, QS-2, Anexos A y B) y Diana (QS-3, Anexo C) revisaron el documento y lo aprobaron sin cambios.
