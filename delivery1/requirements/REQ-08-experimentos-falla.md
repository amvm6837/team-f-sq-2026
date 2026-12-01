# REQ-08 — Experimentos de inyección de fallas (y demostración para la sustentación)

## Objetivo
Demostrar que los tests revelan fallas: "romper algo a propósito y observar", como en el Lab 1 (E1.1, E2.1, E3.1). Esto es justo lo que falló en la presentación: se indujo un fallo y todo siguió verde.

## Requisitos
- Cada experimento se define con: ID (`FX-n`), componente, cambio exacto, test(s) que deben fallar, resultado observado y reversión.
- Los cambios se aplican de forma **automatizable y reversible**: parches guardados en `delivery1/experiments/` y un modo del runner o un script que aplica, ejecuta, guarda la salida y revierte siempre, aunque falle. Nunca dejar código de producción modificado.
- La salida de cada experimento queda en `results/experiments/FX-n.txt`.

## Experimentos mínimos
| ID | Tier | Cambio | Debe fallar |
|---|---|---|---|
| FX-1 | Datos | quitar el único `(REALM_ID, NAME)` de `ORG` (BD de prueba) | DT-1.1 |
| FX-2 | Datos | quitar el NOT NULL de `ORG_DOMAIN.ORG_ID` | EX-2.3 |
| FX-3 | Datos | quitar el oráculo de un caso (análogo a E1.2) | **nada falla**: muestra por qué hace falta el oráculo |
| FX-4 | Lógica | invertir el resultado de `validateEmailDomainMatch` | DT-3.6, DT-3.7, DT-3.10, DT-3.11 |
| FX-5 | Lógica | cambiar el mensaje `Email not set` | EP-3.1 / BV-3.x |
| FX-6 | API | eliminar `requireManage` en `delete()` | el caso 403 de delete |
| FX-7 | API | intercambiar 404 y 403 en `get(orgId)` | los casos 404 y 403 |
| FX-8 | UI | quitar el `try/catch` de `save` | EX-6.2 |
| FX-9 | Runner | correr el **runner antiguo** con FX-4 aplicado | muestra "todo verde" (evidencia de la causa raíz) frente al runner nuevo en rojo |

## Guion de sustentación (entregable de este REQ)
`delivery1/SUSTENTACION.md`, de 1 a 2 páginas:
1. Objetivo y alcance en tres frases: qué es una prueba de componente, qué está dentro y qué queda fuera (integración, E2E, rendimiento).
2. Orden de la demo: entorno ya levantado → comando único en verde → FX-4 en rojo → revertir → FX-8 en rojo → revertir.
3. Preguntas probables del profesor y sus respuestas (por qué este doble, qué suposición hace, por qué sobrevive un mutante, qué no puede detectar el nivel de componente).
4. Checklist previa: Docker arrancado, imágenes y caché descargadas, primera compilación hecha.

## Criterios de aceptación
- [x] Los nueve experimentos se ejecutaron y su salida está en `results/experiments/`. Se ejecutaron **15** (FX-1…FX-15), todos **CONFIRMADOS** en un solo lote limpio de 1030 s (`results/experiments/_resumen-ejecucion.txt`, `FX-n.txt`). FX-10…FX-15 completan la demostración para los casos que nada ponía en rojo.
- [x] Después de todos los experimentos, `git diff` / comparación del árbol de `keycloak/src/main` está vacío. 0 cambios en `keycloak/**/src/main` (`results/experiments/verificacion-produccion-intacta.txt`); `schema-check` da 25/25; `server-spi` está reinstalado desde HEAD.
- [x] Existe `SUSTENTACION.md` y la demo completa dura menos de 10 minutos con el entorno caliente (medido). Demo medida: **3 min 22 s**; runner completo 102 s, FX-4 83 s y FX-8 17 s (`results/demo-cronometrada.txt`).

## Bitácora
- 2026-11-30 · **Infraestructura.**
  - `delivery1/experiments/`: `FX-n.env` (definición), `parches/` (reemplazos exactos), `run-experiment.sh` (driver) y `README.md`.
  - `scripts/aplicar-parche.py`: adapta a CRLF. No se usa `git apply` porque la copia tiene CRLF.
  - El driver aplica el cambio, ejecuta `run-tests.ps1 -Tier <tier>`, compara el rojo observado (FAIL o ERROR) con el esperado y **siempre** revierte (`trap EXIT`). Después verifica la reversión: archivo = HEAD, `schema-check` y test restaurado con `cmp`.
- 2026-11-30 · **Velocidad.** `run-java.sh` pasa `-Dmaven.compiler.useIncrementalCompilation=false`, que en maven-compiler 3.x significa recompilar solo los fuentes modificados. Un experimento Java pasó de unos 5 min a unos 85 s.
- 2026-11-30 · **Consolidación caso por caso** (regla 2 de CLAUDE.md):
  - PIT con `-DfullMutationMatrix=true` (`results/pit-matriz/`): 48 IDs Java con al menos un mutante que los mata.
  - Mutantes del esquema "sobre-restrictivos" (`scripts/mutacion-esquema.sh aceptados`, A-01…A-15, 15/15 muertos, `results/experiments/mutacion-esquema-aceptados.txt`) para los casos del lado aceptado. A-08 se reformuló para que la FK apunte a un catálogo con los realms de los fixtures. A-15 (PK de ORG) se aplicó sobre una **copia** de la BD (`CREATE DATABASE … TEMPLATE`), porque la referencian 4 FKs.
  - Mutaciones de UI E-U5…E-U10 (`results/ui-fallas-inyectadas.txt`).
  - FX-10…FX-15 para los 10 IDs Java restantes. FX-13 muta `AbstractSimpleValidator` (módulo `server-spi`) y reinstala el jar antes y después.
  - Resultado: **114/114** casos con rojo demostrado (anexo A del documento).
- 2026-11-30 · **Defectos del propio driver** encontrados al ejecutar, todos corregidos:
  - (a) El modo `todos` usaba `ls | xargs basename` y partía la ruta con espacios en "experimentos" basura.
  - (b) Si el runner no arrancaba, el driver leía un `results/latest` viejo. Ahora exige una corrida nueva.
  - (c) FX-10 produce un NPE: DT-3.1 queda en ERROR, que también es rojo. Ahora se cuenta FAIL o ERROR.
  - (d) Un lote lanzado con `&` siguió vivo sin que se viera y corrió en paralelo con otro. Se mezclaron salidas y quedó `OrganizationMemberValidator.java` mutado tras un corte abrupto (SIGKILL: ningún trap corre). Se restauró, se verificó contra HEAD y se reinstaló `server-spi`. Se agregaron un **candado** (`results/experiments/.lock`) y el modo `restaurar`, se borraron las salidas mezcladas y se repitió todo en un único lote limpio.
- 2026-11-30 · `bash delivery1/experiments/run-experiment.sh todos` → 15/15 CONFIRMADO, 1030 s.
  - FX-3: el runner sale VERDE (exit 0) sin `UK_ORG_NAME` porque se quitó el oráculo de DT-1.1. Esa es la lección de E1.2.
  - FX-9: con FX-4 aplicado, el runner antiguo dice **4/4 tiers PASS**. Incluye el tier SQL, que pasa aunque no hay `psql` en el host. El runner nuevo da 6 FAIL y exit 1.
- 2026-11-30 · Demo cronometrada (runner verde → FX-4 → FX-8) → **202 s** (`results/demo-cronometrada.txt`). Se escribió `SUSTENTACION.md`.
