# REQ-07 — Adecuación: cobertura y mutación medidas

## Objetivo
Cumplir §3.6 con números **medidos** y un análisis de ellos. Sustituye `evidence/branch-coverage.md` y `evidence/mutation-testing.md`, cuyos datos no provienen de ninguna ejecución (se moverán a `evidence/_obsoleto/`).

## Cobertura de ramas (una por componente)
| Componente | Herramienta | Alcance |
|---|---|---|
| `OrganizationMemberValidator`, `OrganizationResource`, `OrganizationsResource` | JaCoCo en `java-tests` | solo esas clases; reporte por clase con ramas cubiertas y no cubiertas |
| `DetailOrganization` | cobertura v8 de vitest en `ui-tests` | solo ese archivo |
| `ORG`, `ORG_DOMAIN` | no existe una herramienta estándar de cobertura de ramas para DDL | definir y reportar **cobertura de restricciones**: por cada restricción, si se ejercitó su lado aceptado y su lado rechazado. Explicar por qué esta es la medida adecuada |

Para cada componente: el porcentaje, la lista de ramas o líneas no ejecutadas con su número real, y por qué quedan sin ejecutar (p. ej. código inalcanzable sin integración, o un caso que falta y se agrega).

## Mutación (al menos dos componentes; objetivo: tres)
| Componente | Herramienta |
|---|---|
| `OrganizationMemberValidator` | PIT (plugin Maven), solo esa clase como objetivo y solo sus tests |
| `OrganizationResource` + `OrganizationsResource` | PIT |
| Datos (opcional pero valioso) | mutación manual del esquema: quitar cada restricción una por una y correr la suite. Mutante muerto = algún caso pasa a FAIL. Se puede automatizar en REQ-08 |

Procedimiento obligatorio (como en E2.3):
1. Correr PIT con los tests iniciales y guardar el reporte (`results/pit-antes/`).
2. Tabla de mutantes sobrevivientes: línea real, mutador, por qué sobrevive (oráculo débil, caso faltante o mutante equivalente).
3. Fortalecer o agregar tests y documentar qué cambió (ID → cambio).
4. Correr de nuevo (`results/pit-despues/`) y comparar el puntaje antes y después.
5. Justificar cada mutante equivalente.

## Criterios de aceptación
- [x] Los reportes HTML/XML de JaCoCo, vitest y PIT (antes y después) están en `results/`: `jacoco-{antes,despues}/`, `pit-{antes,despues}/`, `cobertura-ui-{antes,despues}/` y `mutacion-esquema-{antes,despues}.txt`.
- [x] Cada número del documento se puede rastrear a uno de esos archivos. `evidence/adecuacion-REQ-07.md` cita la fuente de cada tabla. Los resúmenes se generan con `scripts/jacoco-alcance.py` y `scripts/pit-resumen.py` a partir de `jacoco.xml` y `mutations.xml`.
- [x] Existe un análisis escrito de sobrevivientes con números de línea reales: `evidence/adecuacion-REQ-07.md` §2.2 (líneas 55, 68, 83, 105 y 136) y `results/pit-despues/sobrevivientes-antes-y-quien-los-mata.md`.
- [x] La configuración de JaCoCo/PIT queda en el `pom` de `services` (perfil o propiedades de test) y está documentada. No cambia código de producción. Perfil `sq-adecuacion` en `keycloak/services/pom.xml`; `git status keycloak/services/src/main` vacío.

## Bitácora
- 2026-11-30 · Versiones consultadas en Maven Central y npm: JaCoCo 0.8.16, PIT 1.30.2, `pitest-junit5-plugin` 1.2.3 y `@vitest/coverage-v8` 4.1.11 (igual a vitest).
  Perfil `sq-adecuacion` en `services/pom.xml`. El `argLine` del Surefire padre no tenía `@{argLine}`, así que el perfil antepone `@{sqJacocoArgLine}`. Se agregó `junit-platform-launcher` 6.1.3 como dependencia del plugin de PIT, para JUnit 6.
- 2026-11-30 · `bash delivery1/scripts/mutacion-esquema.sh` → **27/27** mutantes del esquema muertos y `schema-check` 25/25 al final (`results/mutacion-esquema-antes.txt`).
- 2026-11-30 · JaCoCo antes → validador 36/36 ramas y 66/67 líneas (`getId` l. 55 sin cubrir). `OrganizationResource` 7/8 y `OrganizationsResource` 9/10 ramas en el alcance (guard `session == null`, l. 68/83). `results/jacoco-antes/`.
- 2026-11-30 · PIT antes → 94 mutantes; en el alcance **57/62 = 91,9 %**. No muertos: l. 55 (NO_COVERAGE), 68, 83, 105 y 136 (`results/pit-antes/`).
- 2026-11-30 · Cobertura UI antes → ramas 100 %, sentencias 90,9 %; sin ejecutar las l. 108, 165 y 206 (`results/cobertura-ui-antes/`).
- 2026-11-30 · **Fortalecimiento** (ID → cambio):
  - EP-3.5 (`getId`), EX-4.4 y EX-5.5 (construcción sin sesión), EX-5.6 (`create` con la feature deshabilitada);
  - ST-6.3 y ST-6.4 (habilitar/deshabilitar en la cabecera);
  - EX-2.11, EX-2.12 y EX-2.13 (PK compuesta y `ID` NOT NULL de ORG_DOMAIN, detectados al medir la cobertura de restricciones).
  - Mutantes de esquema nuevos: M-D28, M-D29 y M-D30.
- 2026-11-30 · Después:
  - JaCoCo → 100 % de ramas y líneas en el alcance de las 3 clases (`results/jacoco-despues/`).
  - PIT → **61/62 = 98,4 %** en el alcance. Cada sobreviviente anterior lo mata el caso nuevo esperado (`results/pit-despues/sobrevivientes-antes-y-quien-los-mata.md`). Queda solo la l. 136, **equivalente**, justificada en `evidence/adecuacion-REQ-07.md` §2.2.
  - UI → sentencias 93,9 % y ramas 100 %; las l. 165 y 206 quedan justificadas.
  - Esquema → **30/30**; cobertura de restricciones 50/52 → **52/52** lados.
- 2026-11-30 · `evidence/branch-coverage.md` y `evidence/mutation-testing.md` se movieron a `evidence/_obsoleto/` (`git mv`), con un README que explica por qué.
- **No se hizo:** Stryker en UI (opcional en este REQ). En su lugar hay 4 mutaciones manuales, E-U1…E-U4, todas muertas.
