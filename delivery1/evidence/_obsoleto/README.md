# Evidencia obsoleta (NO usar)

`branch-coverage.md` y `mutation-testing.md` son de la entrega original.
**Sus datos no provienen de ninguna ejecución.** Describen cobertura hipotética ("would be collected") y mutantes en líneas aproximadas ("~line 32"), e incluyen mutaciones sobre código que no existe, como `Response.ok → notFound` en `get()`.
Se conservan solo como registro del diagnóstico (CLAUDE.md, punto 7).

Los números medidos están en:
- `../adecuacion-REQ-07.md`
- `../../results/jacoco-*`, `../../results/pit-*`, `../../results/cobertura-ui-*` y `../../results/mutacion-esquema.txt`

## Archivos de la entrega original movidos en REQ-09

Contradicen los resultados medidos o el contrato real:
- Componentes de datos modelados como entidades JPA en lugar de restricciones del esquema.
- Casos "válidos" que violan el esquema.
- 404/403 asignados a `OrganizationResource.get()`.
- Pruebas que nunca se ejecutaron.

Archivos:
- `team-F-p1.md`, `team-F-p1-en.md` y `team-F-p1-es-original.md`: el documento entregado (nota 2.0).
- `component-contracts.md`, `component-inventory.md` y `test-design-*.md`: los insumos de ese documento.

Fuente vigente: `../team-F-p1-es.md`, junto con `../diseno-REQ-02-03-04.md`, `../diseno-REQ-05.md` y `../adecuacion-REQ-07.md`.
