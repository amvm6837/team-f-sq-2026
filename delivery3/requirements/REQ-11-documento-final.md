# REQ-11 — Documento `team-F-p3` (PDF)

## Objetivo
Un documento con las 7 secciones del PDF §4.1, entregado como `team-F-p3.pdf` por Classroom antes del **viernes 11-dic-2026, 23:59**. Lo sube una sola persona.

## Tareas
1. Fuente única: `../evidence/team-F-p3-es.md`.
2. `python -I scripts/generar-pdf.py` → `../team-F-p3.pdf` (Markdown → HTML → Chrome/Edge *headless*, como en D2).
3. Completar los nombres de §1.

## Criterios de aceptación
- [x] Las 7 secciones, con cifras citadas a `results/`.
- [x] Nombres completos de los integrantes.
- [x] Tabla completa de casos (ID, funcionalidad, FR, técnica, entradas, esperado) como Anexo A.
- [x] PDF generado con el formato de la entrega 2 (portada UNAL, Quattrocento Sans).
- [ ] Revisión final del equipo y entrega en Classroom.

## Bitácora
- **2026-12-07** — Borrador completo. Faltan los nombres y la revisión del equipo.
- **2026-12-11** — Nombres en §1; URL del repositorio en §2; Anexo A con los 57 casos y los modelos; `generar-pdf.py` con portada y estilo de `docs/[REFERENCIA] team-F-p2.docx.pdf` (fuentes y escudo en `assets/`). PDF de 10 páginas.
- **2026-12-11 (2)** — Revisión con el equipo: el PDF se explica solo (el profesor solo ve el PDF). Sin rutas internas: lo esencial va en el texto y la evidencia, como enlaces a GitHub (rama `entregable-3`). "D2" → "Entrega 2". Tabla de convenciones al inicio. §3.1: razones de las no elegidas. §3.2: columnas "documentado" / "[Suposición] y de dónde sale". §4: escenario encadenado C propuesto. §6: mejoras propuestas. Anexo B: sesión exploratoria (copia de `evidence/exploratoria-REQ-08.md`). H-2: "dos sesiones" → "la sesión exploratoria" (solo hay una en `results/`).
- **2026-12-11 (3)** — Presentación de < 6 min: `evidence/team-F-p3-deck.md` (guion y notas) → `scripts/generar-pptx.py` → `team-F-p3-presentacion.pptx`. Portada + 6 slides (qué se probó, diseño y resultados, escenarios A y B, implementación, control de datos, experimentos), con el estilo de `docs/[REFERENCIA] Entrega-2-Team-F.pptx`; fuentes Space Grotesk e IBM Plex Mono (OFL) en `assets/fonts/`.
