# REQ-10 — Adecuación: matriz de trazabilidad y requisitos no verificados (PDF §3.4)

Fuente: corrida de referencia `results/20261207-191148-referencia/` (`trazabilidad.txt`, `veredictos.txt`).
La matriz la produce la propia suite (marcador `fr` y *hooks* de `conftest.py`), no se escribe a mano.
El PDF no fija un umbral: lo que se evalúa es el análisis.

## 1. Matriz requisito → casos → veredictos

| FR | Casos (API · UI) | N.º | Veredictos | Profundidad |
|---|---|---|---|---|
| FR-01 Crear | T01, T02 · U1 | 3 | 3 PASS | Media: caminos válidos, por API y por UI |
| FR-02 Nombre obligatorio y único | T03, T04, T05 · U2 | 4 | 4 PASS | Media: vacío, en blanco, duplicado. **Sin límite de longitud** (no especificado) |
| FR-03 Reglas del alias | T01, T06–T15 | 11 | 11 PASS | **Alta**: las 6 sub-reglas, cada una con al menos un caso |
| FR-04 Dominio no compartido | T16, T17 | 2 | 2 PASS | Baja: solo en el alta. No se probó con `PUT` ni con concurrencia |
| FR-05 Dominios en minúsculas | T17, T18 · U1 | 3 | 3 PASS | Media |
| FR-06 Forma del dominio | T19–T24, T24b, T24c | 8 | 7 PASS, **1 FAIL (T24)** | **Alta**: particiones y valores límite en los dos lados de cada límite |
| FR-07 Agregar miembro | T25, T26, T27 · U3, U4 | 5 | 5 PASS | Media |
| FR-08 Quitar miembro | T28, T31 | 2 | 2 PASS | Media: los dos tipos de membresía. **Solo por API** |
| FR-09 Tipo de membresía | T29–T32 | 4 | 4 PASS | Alta: todas las transiciones del modelo de estados |
| FR-10 Invitar | T33, T34, T34b, T37, T44 · U3 | 6 | 6 PASS | Media: envío, correo inválido, usuario existente, organización deshabilitada |
| FR-11 Reenviar / eliminar invitación | T35, T36 · U5 | 3 | 3 PASS | Media |
| FR-12 Aceptar invitación | U3, U6 | 2 | 2 PASS | **Baja**: solo la persona **nueva** (registro). La persona **existente** no se probó |
| FR-13 Deshabilitar | T38–T44 · U4 | 8 | 8 PASS | **Alta**: las 4 reglas de la tabla de decisión, más gestionable, rehabilitar e invitar |
| FR-14 Eliminar | T45–T48 · U4 | 5 | 5 PASS | Alta: las 2 reglas de la tabla y el id inexistente |

**Cobertura de requisitos: 14/14 FR con al menos 2 casos. 13/14 sin fallas; FR-06 con 1 FAIL (H-1).**
Como en el cierre del laboratorio, la cobertura mide **extensión, no fuerza**. FR-03 tiene 11 casos y FR-12 tiene 2. Que un FR tenga casos no significa que todas sus condiciones estén verificadas (§2).

**Cuánto aporta cada nivel, según los experimentos** (`experimentos-REQ-07.md`):
- defecto de valor límite (E1.2): lo detectó **solo la API** (T19);
- defectos del recorrido de la persona (E2.1, E1.3): los detectó **solo la UI** (U3–U6).

Las dos capas se necesitan; ninguna reemplaza a la otra.

## 2. Condiciones de los requisitos que **quedan sin verificar**

No hay un FR completamente sin verificar, pero sí **condiciones** dentro de ellos:

| FR | Condición no verificada | Por qué |
|---|---|---|
| FR-01 | Crear desde la UI con **alias explícito** y con varios dominios | U1 usa un solo dominio y el alias por defecto; el resto se cubre por API |
| FR-02 | Duplicado al **editar** (`PUT` con el nombre de otra organización) | No se diseñó el caso; la regla de unicidad solo se probó en el alta |
| FR-03 | Inmutabilidad del alias **por la UI** | Según el formulario de la Admin Console, el campo se deshabilita al editar (`OrganizationForm.tsx:71`, `isDisabled={readOnly}`). No se observó: ningún test lo afirma |
| FR-04 | Unicidad del dominio al **editar** y bajo **concurrencia** | En D2 la carrera de nombres dio 500 (H-2 de D2); la de dominios no se probó |
| FR-06 | Comodín con exactamente 10 partes contando el `*` | Ambiguo en la fuente (PR-2); se evitó a propósito |
| FR-07 | Agregar desde la sección **Users** de la Admin Console | Hay otro camino de UI documentado (`mem.adoc:22-24`) que no se recorrió |
| FR-08 | Quitar **por la UI** | Solo por API |
| FR-10 | Contenido del correo (saludo con nombre y apellido) y estado **Expired** | Ver una invitación vencida exige esperar a que venza (E2.3 muestra que la vigencia es configurable: se podría bajar a segundos en un caso futuro) |
| FR-11 | "Fresh expiration time" al reenviar | No se comparó `expiresAt` antes y después |
| FR-12 | Aceptación por un **usuario existente** (confirmación) y por **IdP** | El primero requiere el flujo del enlace con login, no diseñado. El segundo requiere un IdP desplegado (fuera de la selección) |
| FR-13 | Login **por IdP** de los miembros de una organización deshabilitada; tokens **sin** los metadatos de la organización para los no gestionados (`org.adoc:71`) | No hay IdP desplegado, y los *claims* de organización no se seleccionaron |
| FR-14 | Que los **IdP vinculados** se desvinculen y permanezcan | Sin IdP |

**Funcionalidades fuera de la selección** (riesgo residual, REQ-02 §1): IdP y enrutamiento por dominio, grupos de organización, atributos y *claims*.

**Lo que ningún requisito dice, y por tanto no se verifica.** Lo encontró la exploración, no la suite (`exploratoria-REQ-08.md`):
- longitudes máximas (X05 → H-2);
- mayúsculas en nombres y alias (X02, X06);
- espacios en el nombre (X03);
- dominios de una parte (X08) y *punycode* (X10);
- invitación duplicada (X14);
- registro por invitación con el autorregistro deshabilitado (X17);
- vigencia de las invitaciones (E2.3).

## 3. Lectura

- La matriz muestra **dónde la evidencia es más débil**: FR-04, FR-08 y FR-12.
  FR-12 es el más débil de los tres. Es el único con solo 2 casos, ambos de UI, y la aceptación por un usuario existente no se probó.
  Es también el FR de la funcionalidad de mayor riesgo (F4).
- **Siguiente inversión recomendada**:
  1. U7: aceptación por un usuario existente (FR-12);
  2. el duplicado al editar (FR-02, FR-04);
  3. convertir X05, X14 y X15 en requisitos y casos.
