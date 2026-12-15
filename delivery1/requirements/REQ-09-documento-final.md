# REQ-09 — Documento entregable `team-F-p1`

## Objetivo
Reescribir el documento con la estructura de §4.1 (secciones 1–9), con datos reales y con la claridad de objetivo y alcance que pidió el profesor.

## Fuente y salida
- Fuente única: `delivery1/evidence/team-F-p1-es.md` (en español).
- `team-F-p1.md`, `team-F-p1-en.md` y los `.md` sueltos de evidencia que contradigan los resultados se mueven a `evidence/_obsoleto/` (no se borran).
- Salida: `delivery1/team-F-p1.pdf` (§4.2).

## Estructura obligatoria
0. **Objetivo y alcance** (nuevo; responde al feedback): qué se verifica, a qué nivel, qué queda fuera y por qué.
1. Equipo: nombre y nombres completos.
2. Sistema: Keycloak; descripción breve; tiers y tecnologías (PostgreSQL/Liquibase, Java/JAX-RS, React/TypeScript); versión bajo prueba según REQ-00.
3. Componentes: tabla con tier, tipo, componente, ubicación real en el código, dependencias y justificación **por riesgo** (criticidad, complejidad, frecuencia de cambio, historial de defectos; si se cita historial, que sea verificable).
4. Contratos: pre, post, invariantes y comportamiento excepcional, con su **fuente**. Lo que sale solo del código va marcado **[Suposición]**.
5. Diseño de pruebas: tabla con ID, componente, condición, técnica, entradas y resultado esperado. Deben aparecer EP+BVA, transición de estados o tabla de decisión, y casos excepcionales de **cada** componente.
6. Aislamiento: por componente, dependencias → doble, control del no determinismo y suposiciones de los dobles.
7. Implementación y ejecución: herramientas por tier, **el comando** de REQ-06 y la evidencia (extractos del resumen y referencia a `results/`).
8. Adecuación: los números y el análisis de REQ-07.
9. Hallazgos: defectos (esperado vs. observado), problemas de especificación (p. ej. la precondición de permisos de `OrganizationResource.get()` solo está en un comentario; cualquier diferencia entre changelog y catálogo) y componentes difíciles de probar, con el motivo (estáticos, casts, compilación pesada).

## Trazabilidad (control de calidad del documento)
Una matriz ID → test (archivo y método) → veredicto en `results/` → mutantes que mata. Criterio: no hay IDs huérfanos en ninguna dirección.

## Criterios de aceptación
- [x] Cada cifra y cada veredicto del documento tiene su archivo fuente en `results/`. Cada sección cita su archivo. Las tablas de §5, §7.3, §7.4 y el anexo A se **generan** desde `results/` con `scripts/documento.py`.
- [x] Ninguna frase usa condicional sobre resultados ("would be", "se obtendría"). `grep -iE "would|ría|rían|hubiera|podría|debería"` sobre el documento → 0. Se reescribieron 3 frases y el único riesgo no ejecutado (H-E1) quedó marcado como tal.
- [x] La matriz de trazabilidad está completa y sin huérfanos. `documento.py` falla si hay huérfanos: 114 IDs en el catálogo = 114 tests en el código = 114 veredictos en la corrida de referencia, con 114/114 casos con rojo demostrado.
- [x] El PDF se llama `team-F-p1.pdf`, es legible y las tablas no se cortan. `delivery1/team-F-p1.pdf`, A4, 17 páginas. Se revisó renderizando las páginas a PNG (`pdftoppm` en un contenedor). Las cabeceras de tabla se repiten y las filas no se parten.
- [ ] Un miembro del equipo que no lo escribió puede ejecutar el comando de la sección 7 siguiendo solo el README, y obtiene el mismo resultado. **Pendiente del equipo:** requiere que lo haga una persona distinta de quien lo escribió. Lo único verificado es que siguiendo el README en esta máquina se obtiene 114/114, varias veces.

## Bitácora
- 2026-11-30 · Se leyó el enunciado (`docs/[SQ_2026ii] - Project Delivery 1.pdf`, §3.1–3.6 y §4.1–4.2).
- 2026-11-30 · Se movieron a `evidence/_obsoleto/` (`git mv`) los documentos que contradicen los resultados: `team-F-p1.md`, `team-F-p1-en.md`, `component-*.md` y `test-design-*.md`. También va ahí una copia del `team-F-p1-es.md` original.
- 2026-11-30 · Se reescribió `evidence/team-F-p1-es.md` (fuente única). Estructura: §0 objetivo y alcance (nuevo), §1–9 de §4.1 y anexo A de trazabilidad.
  La justificación por riesgo de §3 usa la frecuencia de cambio **verificable** en upstream (`results/frecuencia-cambio-upstream.txt`, generado con `git log` sobre el clon).
  Esa fuente también permitió vincular H-E1 con el commit `9da3ba79` y H-A0 con `aa5623e2`.
- 2026-11-30 · **Catálogo único de casos** (`scripts/casos.py`, 114) → `scripts/documento.py` genera la tabla de §5, el extracto de §7.3, la tabla de experimentos de §7.4 y el anexo A. Verifica que no haya huérfanos y que cada caso tenga rojo demostrado.
- 2026-11-30 · **Sección 1:** el equipo pidió dejar el marcador «[COMPLETAR: nombres completos de los integrantes]». Una vez completado, se regenera el PDF con `python -I delivery1/scripts/generar-pdf.py`.
- 2026-11-30 · `python -I delivery1/scripts/generar-pdf.py` (python-markdown → HTML → Chrome headless) → `delivery1/team-F-p1.pdf`.
  Primera versión: las listas que seguían a un párrafo salían en línea (python-markdown exige una línea en blanco) y las columnas angostas cortaban palabras. Se corrigió en el generador y los IDs se marcaron como no partibles.
  Revisión visual de las páginas 1, 2, 7, 11, 13 y 15.
- 2026-11-30 · Se re-ejecutaron los 60 tests Java sin red → 60/60 (`results/java-tests-sin-red.log`), porque el documento cita esa cifra.
