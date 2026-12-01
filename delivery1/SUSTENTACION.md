# Guion de sustentación: Entrega 1 (Equipo F)

## 1. Objetivo y alcance

- **Prueba de componente:** se ejecuta **un** componente solo y se reemplaza cada dependencia por un doble con una suposición escrita. Se verifica que cumple su contrato: pre, post, invariantes y comportamiento excepcional.
- **Dentro del alcance:** las restricciones de `ORG`/`ORG_DOMAIN` (PostgreSQL real con el esquema de Keycloak, en transacciones que se deshacen), `OrganizationMemberValidator`, `OrganizationsResource`/`OrganizationResource` y la vista `DetailOrganization`, en Keycloak `main@d22c7c58`.
- **Fuera del alcance:** la integración entre componentes reales (REST → JPA → BD), E2E con navegador y rendimiento. Son otros niveles de prueba.

## 2. Orden de la demo

Con el entorno caliente, **3 min 22 s** medidos el 2026-11-30 (`results/demo-cronometrada.txt`).

| # | Qué se muestra | Comando (desde `delivery1/`, PowerShell) | Tiempo medido |
|---|---|---|---|
| 0 | Entorno arriba | `docker compose ps` (debe mostrar `kc-db` *healthy*) | segundos |
| 1 | **Comando único en verde**: 114 veredictos por ID y exit 0 | `pwsh ./run-tests.ps1` | 102 s |
| 2 | **FX-4 en rojo** (lógica): se invierte la comparación de dominio → DT-3.6/3.7/3.10/3.11 en FAIL y exit 1; **se revierte solo** y se verifica contra HEAD | Git Bash, en la raíz del repo: `bash delivery1/experiments/run-experiment.sh FX-4` | 83 s |
| 3 | **FX-8 en rojo** (UI): se quita el `try/catch` de `save` → EX-6.2 en FAIL; se revierte | `bash delivery1/experiments/run-experiment.sh FX-8` | 17 s |
| 4 | (Si hay tiempo) **FX-9**: con FX-4 aplicado, el runner **antiguo** dice "Logic → PASS". Es la causa de la nota anterior | `bash delivery1/experiments/run-experiment.sh FX-9` | unos 90 s |

Qué señalar en pantalla:
- en (1), una línea por ID (`PASS DT-3.7 …`) y el resumen por tier;
- en (2) y (3), el diff aplicado, `FAIL <ID>` con su mensaje (esperado/obtenido), `exit 1`, la REVERSIÓN y "idéntico a HEAD";
- al final, `git status keycloak/services/src/main` vacío.

## 3. Preguntas probables y respuestas

| Pregunta | Respuesta corta | Dónde está |
|---|---|---|
| ¿Por qué el contexto de validación es real y no un mock? | El validador hace un *cast* a `UserProfileAttributeValidationContext`; un mock de la interfaz daba `ClassCastException` (error de la entrega anterior). El real solo acumula errores, así que no hay suposición que hacer y el oráculo lee los errores reales | Documento §6.2 |
| ¿Qué suposición hace el doble de `getMatchingDomain`? | Que devuelve el dominio de la org cuyo nombre coincide con el del email, o null. No probamos el *matching* con comodines: es de `Organizations`, no de esta unidad | §6.2 |
| ¿Por qué `validateUrl` no es un doble? | Es una función pura del mismo dominio sin dependencias externas; sus límites se prueban con BVA (BV-5.4…5.10) | §6.3 |
| ¿Por qué la BD es real en el tier de datos? | El componente *es* el esquema. El aislamiento viene de `ROLLBACK` por caso y de verificar 0 filas residuales | §6.1 |
| ¿Por qué sobrevive un mutante? | `OrganizationMemberValidator:136`: sin brokers, el `return Set.of()` y el filtro sobre un conjunto vacío dan el mismo resultado. Es **equivalente**; matarlo exigiría probar la implementación y no el contrato | §8.2 |
| ¿Por qué la cobertura de `OrganizationsResource` es 33 %? | La clase incluye `search`/`count`, fuera de alcance. En el alcance es 10/10 ramas | §8.1 |
| ¿Cómo saben que cada test puede fallar? | Los 114 casos tienen al menos una falla inyectada que los puso en rojo: 15 experimentos FX, PIT con matriz completa, 45 mutantes de esquema y 10 mutaciones de UI. Anexo A | §7.4, anexo A |
| ¿Por qué la entrega anterior salía verde? | Su runner simulaba lógica, API y UI con `echo`. FX-9 lo reproduce | §9.3 |
| ¿Qué **no** puede detectar el nivel de componente? | Que los dobles mientan sobre la dependencia real: por ejemplo, que `isManaged(null)` lance en lugar de devolver `false`, o que la consulta JPA no respete la unicidad por realm. También la integración REST↔JPA↔BD, la configuración real de permisos de Keycloak y el render en un navegador real. Por eso cada doble declara su suposición | §6, §9 |
| ¿Encontraron defectos? | `update(null)` da NPE en lugar de 400 (H-A1), y la documentación y el código discrepan sobre dominios sin IdP (H-L1). También problemas de especificación: el 409 no está en OpenAPI, la precondición de permisos solo está en un comentario, y faltan FKs de realm | §9 |

## 4. Checklist previa (el día anterior y 15 min antes)

- [ ] Docker Desktop arrancado, con 8 GB o más de RAM asignada.
- [ ] `cd delivery1; docker compose up -d kc-db` → `docker compose ps` muestra `kc-db` *healthy*. Si el volumen es nuevo: `docker compose run --rm kc-schema`.
- [ ] Imágenes descargadas y cachés pobladas: `docker compose run --rm java-tests build` (una vez, unos 13 min) y `docker compose run --rm ui-tests install`.
- [ ] Una corrida previa en verde: `pwsh ./run-tests.ps1` → exit 0. Así quedan calientes Maven (compilación incremental) y wireit.
- [ ] `git status keycloak/services/src/main` vacío. Si un experimento se interrumpió: `bash delivery1/experiments/run-experiment.sh restaurar`.
- [ ] No dejar otro lote de experimentos corriendo. El driver tiene un candado (`results/experiments/.lock`) e impide lotes simultáneos.
- [ ] Tener abiertos el documento (`team-F-p1.pdf`) y `results/latest/resumen.txt`.
