# REQ-03 — Diseño de casos de prueba (PDF Delivery 3 §3.2)

Los casos se derivan de los requisitos de `requisitos-REQ-02.md`, **no** del comportamiento observado.
Como en el Lab 3 §4.1, la **amplitud** va por la API (`T##`): es más rápida y más estable. La **UI** (`U#`) se reserva para los escenarios representativos y para los dos escenarios que encadenan funcionalidades.

Técnicas usadas (PDF §3.2 pide al menos una):

| Técnica | Dónde |
|---|---|
| **Partición de equivalencia (PE)** | Nombres (T01–T05), alias (T06–T14), dominios (T16–T22), correos (T33, T34, T34b) |
| **Valores límite (VL)** | Partes de un dominio: 2 base (T19) y 1 base (T20); 10 y 11 partes, exacto (T23, T24) y con comodín (T24b, T24c) |
| **Transición de estados (TE)** | Membresía: sin membresía → UNMANAGED ↔ MANAGED → quitado (T25–T32); habilitada ↔ deshabilitada (T43) |
| **Tabla de decisión (TD)** | Habilitada × tipo de membresía → ¿puede autenticarse? (T38–T41); tipo de membresía → ¿la cuenta sobrevive al borrar la organización? (T46, T47) |
| **Escenario (ESC)** | U1–U6. Dos escenarios **encadenan funcionalidades**: **U3** (F4 → F3) y **U4** (F3 → F5 → F6) |

Cursos: **P** = principal, **E** = excepción.
"Rechazo" = respuesta 400 o 409 **con** mensaje de error, y el número de organizaciones no cambia (PR-1 de REQ-02).
Cada test crea sus propios datos con un sufijo único (`-<8 hex>`), así que las entradas de la tabla muestran ese sufijo como `…`.

## 1. Modelos de las técnicas

**Transición de estados de la membresía (FR-07 a FR-09):**

```
                 agregar (T25)                  PUT MANAGED (T29)
 SIN_MEMBRESÍA ───────────────▶ UNMANAGED ─────────────────────▶ MANAGED
       ▲                          │  ▲      PUT UNMANAGED (T30)     │
       │      quitar (T28)        │  └──────────────────────────────┘
       └──────────────────────────┘                                 │ quitar (T31)
   (la cuenta sigue en el realm)                                    ▼
                                                     CUENTA ELIMINADA DEL REALM
 Transiciones inválidas: agregar estando ya en UNMANAGED (T26), agregar un usuario inexistente (T27),
 PUT con un tipo que no existe (T32).
```

**Tabla de decisión de la autenticación (FR-13):**

| Regla | Organización habilitada | Tipo de membresía | ¿Puede autenticarse? | Caso |
|---|---|---|---|---|
| R1 | Sí | UNMANAGED | Sí | T38 |
| R2 | Sí | MANAGED | Sí | T39 |
| R3 | No | UNMANAGED | Sí (`org.adoc:71`) | T40 |
| R4 | No | MANAGED | **No** (`org.adoc:69`) | T41, U4 |

**Tabla de decisión de la eliminación (FR-14):** UNMANAGED → la cuenta permanece y puede autenticarse (T46); MANAGED → la cuenta se elimina (T47, U4).

## 2. Tabla de casos

| ID | Func. | FR | Técnica | Curso | Entradas | Resultado esperado |
|---|---|---|---|---|---|---|
| T01 | F1 | FR-01, FR-03 | PE (válida) | P | nombre `acme-…`, sin alias | 201; listada; `alias` = nombre; `enabled=true` |
| T02 | F1 | FR-01 | PE (válida) | P | nombre `Acme Corp-…`, alias `acme-…`, dominio único, descripción | 201; los 4 campos se guardan tal cual |
| T03 | F1 | FR-02 | PE (inválida) | E | nombre `""` | Rechazo; nada creado |
| T04 | F1 | FR-02 | PE (inválida) | E | nombre `"   "` | Rechazo; nada creado |
| T05 | F1 | FR-02 | PE (inválida) | E | un nombre ya existente, con otro alias | Rechazo; sigue habiendo 1 con ese nombre |
| T06 | F1 | FR-03 | PE (inválida) | E | alias `acme corp-…` (espacio ASCII) | Rechazo |
| T07 | F1 | FR-03 | PE (inválida) | E | alias `acme\corp-…` | Rechazo |
| T08 | F1 | FR-03 | PE (inválida) | E | alias `acme<TAB>corp-…` (carácter de control) | Rechazo |
| T09 | F1 | FR-03 | PE (inválida) | E | alias `*` | Rechazo (reservado) |
| T10 | F1 | FR-03 | PE (válida) | P | alias `acme*corp-…` | 201; alias guardado |
| T11 | F1 | FR-03 | PE (válida) | P | alias `acme/corp:eu-…` | 201; alias guardado |
| T12 | F1 | FR-03 | PE (válida) | P | alias `ácme-ñandú-…` | 201; alias guardado |
| T13 | F1 | FR-03 | PE (inválida) | E | nombre `Acme Corp-…` **sin** alias | Rechazo (el nombre no sirve como alias) |
| T14 | F1 | FR-03 | PE (inválida) | E | alias ya usado por otra organización | Rechazo |
| T15 | F1 | FR-03 | PE (inválida) | E | `PUT` con un alias distinto | Rechazo; el alias no cambia |
| T16 | F2 | FR-04 | PE (inválida) | E | 2.ª organización con el dominio de la 1.ª | Rechazo; la 2.ª no existe |
| T17 | F2 | FR-04, FR-05 | PE (inválida) | E | el mismo dominio en MAYÚSCULAS | Rechazo (es el mismo dominio) |
| T18 | F2 | FR-05 | PE (válida) | P | dominio `Acme-….Example.TEST` | 201; guardado en minúsculas |
| T19 | F2 | FR-06 | VL (2 partes base) | P | `*.d….test` | 201 |
| T20 | F2 | FR-06 | VL (1 parte base) | E | `*.test` | Rechazo |
| T21 | F2 | FR-06 | PE (inválida) | E | `sub.*.d….test` | Rechazo |
| T22 | F2 | FR-06 | PE (inválida) | E | `*.*.d….test` | Rechazo |
| T23 | F2 | FR-06 | VL (10 partes) | P | `p0.….p7.d….test` (10 partes) | 201 |
| T24 | F2 | FR-06 | VL (11 partes) | E | `p0.….p8.d….test` (11 partes) | Rechazo |
| T24b | F2 | FR-06 | VL (comodín, 9 base) | P | `*.p0.….p6.d….test` | 201 |
| T24c | F2 | FR-06 | VL (comodín, 11 base) | E | `*.p0.….p8.d….test` | Rechazo |
| T25 | F3 | FR-07 | TE: SIN → UNMANAGED | P | agregar un usuario existente | 201; `UNMANAGED`; el usuario puede autenticarse |
| T26 | F3 | FR-07 | TE: inválida | E | agregar dos veces | Rechazo; 1 sola membresía |
| T27 | F3 | FR-07 | TE: inválida | E | agregar un id que no existe | Rechazo; 0 miembros |
| T28 | F3 | FR-08 | TE: UNMANAGED → SIN | P | quitar un no gestionado | 204; no listado; la cuenta existe y puede autenticarse |
| T29 | F3 | FR-09 | TE: UNMANAGED → MANAGED | P | `PUT "MANAGED"` | `MANAGED` |
| T30 | F3 | FR-09 | TE: MANAGED → UNMANAGED | P | `PUT "UNMANAGED"` | `UNMANAGED` |
| T31 | F3 | FR-08, FR-09 | TE: MANAGED → eliminado | P | quitar un gestionado | 204; la cuenta no existe (404) y no puede autenticarse |
| T32 | F3 | FR-09 | TE: inválida | E | `PUT "OWNER"` | Rechazo; sigue `UNMANAGED` |
| T33 | F4 | FR-10 | PE (válida) | P | invitar `invitado-…@invitados.test` con nombre | 204; **1** correo a esa dirección con enlace al realm; invitación `PENDING` |
| T34 | F4 | FR-10 | PE (inválida) | E | correo `""` | Rechazo 4xx con mensaje; 0 invitaciones |
| T34b | F4 | FR-10 | PE (inválida) | E | correo `no-es-un-correo` | Rechazo; 0 invitaciones; 0 correos |
| T35 | F4 | FR-11 | ESC | P | reenviar una invitación pendiente | 2 correos en total; sigue 1 invitación |
| T36 | F4 | FR-11 | ESC | P | eliminar una invitación | 204; ya no listada |
| T37 | F4 | FR-10 | PE (válida) | P | invitar a un usuario existente | 204; 1 correo a su dirección; **todavía no** es miembro |
| T38 | F5 | FR-13 | TD R1 | P | habilitada, UNMANAGED | Puede autenticarse |
| T39 | F5 | FR-13 | TD R2 | P | habilitada, MANAGED | Puede autenticarse |
| T40 | F5 | FR-13 | TD R3 | P | deshabilitada, UNMANAGED | Puede autenticarse |
| T41 | F5 | FR-13 | TD R4 | E | deshabilitada, MANAGED | **No** puede autenticarse |
| T42 | F5 | FR-13 | ESC | P | modificar la descripción de una deshabilitada | 204; guardado; miembros intactos |
| T43 | F5 | FR-13 | TE: deshab. → hab. | P | volver a habilitar con un MANAGED | Antes no entra; después sí |
| T44 | F5 | FR-13, FR-10 | PE (inválida) | E | invitar desde una deshabilitada | Rechazo 4xx; 0 invitaciones; 0 correos |
| T45 | F6 | FR-14 | ESC | P | eliminar una organización | 204; `GET` → 404; no listada |
| T46 | F6 | FR-14 | TD (UNMANAGED) | P | eliminar con un miembro UNMANAGED | La cuenta existe y puede autenticarse |
| T47 | F6 | FR-14 | TD (MANAGED) | P | eliminar con un miembro MANAGED | La cuenta no existe y no puede autenticarse |
| T48 | F6 | FR-14 | PE (inválida) | E | eliminar un id inexistente | 404; el número de organizaciones no cambia |
| **U1** | F1, F2 | FR-01, FR-05 | ESC | P | **UI**: crear con nombre, dominio `UI-….Example.TEST` y descripción | Notificación "Organization successfully saved."; la fila muestra el dominio en minúsculas; habilitada |
| **U2** | F1 | FR-02 | ESC | E | **UI**: crear con un nombre ya existente | Notificación de error visible (no la de éxito); sigue habiendo 1 |
| **U3** | **F4 → F3** | FR-10, FR-12, FR-07 | **ESC encadenado A** | P | **UI**: el admin invita → correo → la persona sigue el enlace y se registra | Notificación de enviado; `Pending` en Invitaciones; 1 correo; el registro propone el correo invitado; termina en la consola de cuenta; aparece en Miembros; la invitación desaparece |
| **U4** | **F3 → F5 → F6** | FR-07, FR-13, FR-14 | **ESC encadenado B** | P+E | **UI**: el admin agrega un usuario del realm; se pasa a MANAGED; el admin deshabilita y luego elimina la organización; la persona intenta entrar en cada paso | Listado como miembro; habilitada: entra; deshabilitada: **no entra y ve un mensaje**; eliminada: la cuenta no existe y no entra |
| **U5** | F4 | FR-11 | ESC | E | **UI**: seguir el enlace de una invitación eliminada | No se muestra el formulario de registro; 0 usuarios con ese correo; 0 miembros |
| **U6** | F4 | FR-12 | ESC | E | **UI**: seguir el enlace y registrarse con **otro** correo | Sigue en el registro, con un error; 0 usuarios con el otro correo; 0 miembros |

Total: **51 casos de API** (T01–T48, más T24b, T24c y T34b) y **6 escenarios de UI** (U1–U6). Son 57 tests.

## 3. Por qué 51 por API y solo 6 por la UI

La UI es más lenta (en la corrida de referencia, los 51 casos de API tardan unos 5 s en total, ≈ 0,1 s cada uno, y los 6 escenarios de UI unos 27 s, ≈ 4,5 s cada uno) y más frágil ante cambios de la interfaz.
Las particiones y los límites (T03–T24c) no ganan nada pasando por un formulario.
La UI aporta lo que la API **no puede** mostrar:
- **qué ofrece y qué muestra la interfaz**: notificaciones, marca *Disabled*, mensaje "Account is disabled";
- **el recorrido de la persona invitada**, que solo existe en el navegador: enlace del correo, registro y aterrizaje en la consola de cuenta.

E2.1 y E1.3 lo confirmaron: no cambiaron el veredicto de ninguno de los 51 casos de API, y solo los escenarios de UI se pusieron en rojo (`experimentos-REQ-07.md`).
