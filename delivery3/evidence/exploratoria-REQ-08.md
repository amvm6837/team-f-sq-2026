# REQ-08 — Sesión exploratoria (Lab 3 §6)

**Charter.** Explorar la creación de organizaciones con nombres, alias y dominios inusuales, y de invitaciones con correos inusuales, para descubrir comportamiento que FR-01 a FR-14 no especifican.

**Cómo.** El laboratorio pide una sesión de 20 minutos. Aquí cada sonda quedó en `scripts/exploratoria.py` para que la sesión sea reproducible. El script registra **qué se hizo y qué se observó**, y lo esperado y la clasificación se escribieron a mano, porque son un juicio.
- Corrida: `results/exploratoria-20261207-191231/observaciones.json`, sobre el sistema de la corrida de referencia.
- Dos observaciones más (X17 y X18) salieron al construir los escenarios de UI. Ya están en el script.

Clasificación: **D** = defecto del sistema · **H** = hueco en los requisitos · **A** = aceptable.

| ID | Qué se hizo | Qué se observó | Qué se esperaba | Clase |
|---|---|---|---|---|
| X01 | Nombre `<b>Acme</b><script>alert(1)</script>-…` con alias explícito | 201; se guarda tal cual | Guardarlo es aceptable si toda interfaz lo muestra escapado. **No se verificó en la UI** en esta sesión | H: ningún FR dice qué caracteres admite el nombre. Pendiente: verificar la lista y el detalle en la Admin Console |
| X02 | Dos nombres que solo difieren en mayúsculas (`Mayus-…` / `mayus-…`) | Ambos 201: dos organizaciones distintas | "El nombre es único" no dice si distingue mayúsculas | **H** (PR-4) |
| X03 | Nombre `"  espacios-…  "` | 201; se guarda **con** los espacios | Normalizarlos (como el título del laboratorio), o rechazarlos | **H**. Riesgo: `Acme` y ` Acme` serían dos organizaciones distintas, indistinguibles en la lista |
| X04 | Nombre de 255 caracteres | 201 | — | A |
| X05 | Nombre de **256** caracteres | **500** `"For more on this error consult the server log."`, sin organización | Un rechazo con un mensaje que explique el límite (como cualquier otra entrada inválida, FR-02) | **D → H-2** (y **H**: no hay límite documentado, PR-3) |
| X06 | Dos alias que solo difieren en mayúsculas | Ambos 201 | No especificado | **H** (PR-4) |
| X07 | Dominio con punto final `d….test.` | 400 `Invalid domain format` | Rechazo | A |
| X08 | Dominio de **una sola parte**: `localhost` | **201**; se guarda | FR-06 exige 2 partes base para un **comodín** (`*.com` se rechaza), pero no dice nada de un dominio exacto de 1 parte | **H**. Inconsistente con el espíritu de FR-06: `localhost` como "dominio de la organización" casa con correos `x@localhost` |
| X09 | Dominio con puerto `d….test:8080` | 400 | Rechazo | A |
| X10 | Dominio Unicode `ñandú-….test` | 201; se guarda en Unicode, no en *punycode* | No especificado; un correo `x@xn--…` no casaría | **H** |
| X11 | Dominio con un espacio | 400 | Rechazo | A |
| X12 | El mismo dominio dos veces en la misma organización (`d` y `D`) | 201; queda **uno** (se deduplica en silencio) | Aceptable por FR-05 (es el mismo dominio) | A |
| X13 | Dominio vacío | 400 `Domain name cannot be empty` | Rechazo | A |
| X14 | Invitar dos veces el mismo correo | 2.ª: **409** `User already has a pending invitation`; 1 invitación; 1 correo | No especificado; el comportamiento es razonable | **H** → candidato a requisito y a test |
| X15 | Invitar por correo a quien ya es miembro | **409** `User already a member of the organization`; 0 invitaciones | No especificado; razonable | **H** → candidato a requisito y a test |
| X16 | Invitar `MAYUS-…@X.TEST` | 204; la invitación se guarda en minúsculas y el correo llega a la dirección en minúsculas | Razonable (como FR-05 para dominios) | A (H) |
| X17 | Registrarse por una invitación con `registrationAllowed=false` en el realm | Se muestra el formulario, el registro termina en la consola de cuenta y queda **1 miembro** | La documentación dice que el alta "usa el flujo de autorregistro del realm"; no dice qué pasa si está deshabilitado | **H** (PR-7). Puede ser intencional (la invitación autoriza), pero un admin que deshabilita el registro no lo esperaría |
| X18 | Login de un miembro **gestionado** de una organización **deshabilitada**: solo el usuario, sin contraseña | No pide la contraseña: muestra **"Account is disabled, contact your administrator."** | No especificado | **H**. Revela el estado de una cuenta a quien conozca el usuario. Es un tema de seguridad (fuera del alcance, PDF §2): se reporta como observación |

## Respuestas a las preguntas del laboratorio

**¿Qué observaciones deberían volverse requisitos, y cuáles tests nuevos?**
- **Requisitos nuevos**:
  - longitud máxima del nombre, del alias y de la descripción, con su rechazo (X05);
  - si los nombres y los alias distinguen mayúsculas (X02, X06);
  - normalización de espacios del nombre (X03);
  - dominios de una sola parte (X08);
  - invitación duplicada y a alguien que ya es miembro (X14, X15);
  - registro por invitación con el autorregistro deshabilitado (X17).
- **Tests nuevos**, una vez fijados esos requisitos:
  - un caso de valor límite 255/256 del nombre (se convertiría en un FAIL por H-2);
  - X14 y X15 como casos de excepción de F4;
  - X08 como partición inválida de F2.

**¿Cuáles nunca encontraría un test derivado solo de FR-01 a FR-14?**
Todas las de clase H. Un test derivado de los requisitos solo verifica lo que los requisitos dicen.
El 500 de X05 tampoco: ningún FR menciona la longitud, así que ningún caso de diseño la probaría. Lo encontró la exploración, no la suite.
