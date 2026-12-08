# REQ-02 — Funcionalidades y requisitos funcionales (PDF Delivery 3 §3.1)

Sistema bajo prueba: Keycloak desplegado (versión de REQ-00), feature **Organizations**, vista como caja negra.
Actores: el **administrador** del realm (Admin Console y Admin REST) y la **persona usuaria** (páginas de login, registro y cuenta del realm).
Fuente principal: documentación oficial de la propia versión bajo prueba, `keycloak/docs/documentation/server_admin/topics/organizations/*.adoc` (abreviada `org.adoc` = `managing-organization.adoc`, `dom.adoc` = `managing-domains.adoc`, `mem.adoc` = `managing-members.adoc`).

**Regla de las suposiciones** (PDF §3.1): lo que la documentación no dice, y que el equipo fijó desde la UI, el código o el sentido común, se marca **[Suposición]** con su origen.
El esperado de una suposición se fijó **antes de ejecutar**, y nunca se ajustó a lo observado.

## 1. Selección de funcionalidades por riesgo

Riesgo = impacto si falla × probabilidad de falla. La probabilidad se estima por la complejidad de las reglas, por las partes que cruza el flujo y por lo que ya se vio en D1 y D2.

| ID | Funcionalidad | Actor / punto de entrada | Impacto si falla | Probabilidad | Riesgo | Por qué se elige |
|---|---|---|---|---|---|---|
| **F1** | Crear una organización | Admin: Admin Console, Admin REST | Medio: datos inconsistentes (duplicados, alias inválidos usados en URLs y tokens) | **Alta**: muchas reglas de entrada (nombre, alias, caracteres); en D2 los límites de longitud dieron 500 (H-1) | **Alto** | Es la entrada de toda la feature; las reglas del alias afectan a tokens y URLs |
| **F2** | Gestionar los dominios | Admin | **Alto**: el dominio decide a qué organización pertenece un correo y a qué IdP se redirige el login | **Alta**: reglas de forma (comodín, partes) y unicidad entre organizaciones | **Alto** | Un dominio mal validado desvía la autenticación de usuarios reales |
| **F3** | Gestionar miembros (agregar, quitar, tipo de membresía) | Admin | **Muy alto**: quitar un miembro **gestionado borra la cuenta** | Media: dos tipos de membresía con ciclos de vida distintos | **Alto** | Pérdida irreversible de cuentas |
| **F4** | Invitar miembros por correo (enviar, reenviar, eliminar, aceptar) | Admin + persona invitada; sistema externo SMTP | Alto: alta no deseada o invitación que no llega | **Alta**: cruza tres partes (API, correo, navegador); en D2 se vio un correo sin invitación guardada (H-4) y un tipo de membresía inesperado (H-9) | **Muy alto** | Es el flujo de alta de personas: el que más partes encadena |
| **F5** | Habilitar / deshabilitar una organización | Admin; efecto en el login de la persona | **Muy alto**: control de acceso (quién puede entrar) | Media: depende de la combinación habilitada × tipo de membresía | **Alto** | Es una regla de acceso: un error deja entrar a quien no debe, o deja fuera a quien sí debe |
| **F6** | Eliminar una organización | Admin | **Muy alto**: borra cuentas gestionadas | Media | **Alto** | Pérdida irreversible; la regla depende del tipo de membresía |

**Funcionalidades de Organizations no elegidas (riesgo residual):**
- Vincular IdP y enrutar por dominio (`managing-identity-providers.adoc`). Exige un IdP externo desplegado; ya se cubrió a nivel de integración en D2 (S4).
- Grupos de organización (`managing-groups.adoc`).
- Atributos (`managing-attributes.adoc`).
- *Claims* en tokens (`mapping-organization-claims.adoc`).

## 2. Requisitos funcionales (forma verificable)

| FR | Func. | Requisito | Fuente |
|---|---|---|---|
| **FR-01** | F1 | El administrador puede crear una organización con un **nombre** y, opcionalmente, **alias**, **dominios** y **descripción**. La organización queda listada con esos datos. **[Suposición]** queda **habilitada** al crearse. | `org.adoc:34-52`. Habilitada: [Suposición] de la UI, que muestra el interruptor *Enabled* encendido; la documentación no lo dice. |
| **FR-02** | F1 | El nombre es **obligatorio** y **único** en el realm. **[Suposición]** Un nombre vacío, en blanco o repetido se rechaza con un mensaje de error y **no se crea nada**. | Único: `org.adoc:41`. Obligatorio: [Suposición] del formulario de la Admin Console (`OrganizationForm.tsx:62-66`, `required`). "Mensaje y nada creado": [Suposición]; la documentación no dice qué pasa al violar la unicidad. |
| **FR-03** | F1 | El **alias** cumple estas reglas: (a) es único en el realm; (b) si no se indica, se usa el nombre, y si el nombre tiene caracteres prohibidos hay error; (c) no admite espacios ASCII, caracteres de control ni barra invertida; (d) `*` solo está reservado; (e) se admiten `*` dentro del alias, `/`, `:` y Unicode; (f) **no puede cambiarse** después de creado. Lo que viola una regla se rechaza y no se crea nada. | `org.adoc:44`. |
| **FR-04** | F2 | Un dominio **no puede pertenecer a dos organizaciones** del mismo realm. | `org.adoc:50`, `dom.adoc:99`. |
| **FR-05** | F2 | Los dominios se **almacenan y comparan en minúsculas**. | `dom.adoc:100`. |
| **FR-06** | F2 | Forma del dominio: (a) el comodín `*.` aparece **una sola vez y al inicio**; (b) un comodín necesita **al menos 2 partes** después de `*.` (se rechaza `*.com`); (c) un dominio **no puede tener más de 10 partes**. | `dom.adoc:101-103`. |
| **FR-07** | F3 | Un usuario existente del realm puede agregarse como miembro. Queda como miembro **no gestionado** (`UNMANAGED`) y **sigue pudiendo autenticarse**. **[Suposición]** No se puede agregar dos veces ni agregar un usuario inexistente. | `mem.adoc:46-49`, `:67-80`. Duplicado e inexistente: [Suposición]. |
| **FR-08** | F3 | Al **quitar** un miembro, la cuenta **se conserva** si era no gestionado y **se elimina del realm** si era gestionado. | `mem.adoc:44`, `:48`, sección *Removing a member*. |
| **FR-09** | F3 | El tipo de membresía se cambia con `PUT …/members/{id}/membership-type` a `"MANAGED"` o `"UNMANAGED"`. **[Suposición]** Un valor distinto se rechaza y el tipo no cambia. | `mem.adoc:55-62`. Valor inválido: [Suposición]. |
| **FR-10** | F4 | El administrador puede **invitar por correo**. El sistema envía **un** correo con un enlace a esa dirección, y la invitación queda listada como **Pending**. Invitar a un usuario existente también le envía el correo, pero no lo hace miembro. **[Suposición]** Un correo vacío o mal formado se rechaza y no se envía nada. | `mem.adoc:85-104`, `:127-135`. Correo inválido: [Suposición]. |
| **FR-11** | F4 | **Reenviar** una invitación pendiente envía un correo nuevo. **Eliminarla** la quita de la lista. **[Suposición]** Después de eliminarla, su enlace ya no sirve para registrarse. | `mem.adoc:150-168`. Enlace inservible: [Suposición], derivada de "permanently removes". |
| **FR-12** | F4 | Al aceptar una invitación sin tener cuenta, la persona se registra **obligatoriamente con el mismo correo** invitado. Después queda como **miembro** y la invitación **se elimina**. | `mem.adoc:104-109`, `:177`. |
| **FR-13** | F5 | Una organización **deshabilitada** se sigue pudiendo gestionar. Sus miembros **gestionados no pueden autenticarse** y los **no gestionados sí**. Al volver a habilitarla, los gestionados recuperan el acceso. **[Suposición]** Una organización deshabilitada no puede invitar. | `org.adoc:65-73`. Rehabilitar: se deduce de la misma regla. "No puede invitar": [Suposición] del mensaje "Organization is disabled" del recurso de invitaciones. |
| **FR-14** | F6 | Al **eliminar** una organización, deja de existir y **se borran sus miembros gestionados**. Los usuarios **no gestionados permanecen** en el realm. | `org.adoc:76-86`. |

## 3. Propiedad observable de cada requisito

| FR | Se decide observando… | Punto de entrada / observación |
|---|---|---|
| FR-01 | La respuesta 201, y que la organización aparece en la lista con sus datos y `enabled=true` | API, UI (lista) |
| FR-02, FR-03 | Válido: 201 y lo guardado. Inválido: un rechazo (400/409) **con mensaje**, y el número de organizaciones **no cambia** | API, UI (notificación) |
| FR-04 – FR-06 | Lo mismo, sobre los dominios guardados | API, UI (lista) |
| FR-07 – FR-09 | La lista de miembros y su `membershipType`; si el usuario existe; **si puede autenticarse** | API, token del realm (cliente `sq-login`), UI |
| FR-10, FR-11 | El **buzón del servidor SMTP externo** (Mailpit) filtrado por el destinatario, y la lista de invitaciones | Mailpit (punto de observación), API, UI |
| FR-12 | Qué ve la persona al seguir el enlace, si queda miembro y si la invitación desaparece | Navegador, UI de la Admin Console |
| FR-13, FR-14 | Si el miembro puede autenticarse (token y página de login) y si su cuenta existe | Token del realm, página de login, API |

## 4. Problemas en los requisitos (para la sección 7 del documento)

| # | Problema | Dónde | Cómo se trató |
|---|---|---|---|
| PR-1 | No se dice qué responde el sistema al violar una regla: ni el código ni la forma del mensaje | `org.adoc`, `dom.adoc` | Oráculo tolerante: rechazo 400 **o** 409, mensaje no vacío y nada creado |
| PR-2 | "Un dominio no puede tener más de 10 partes" no aclara si el `*` cuenta como parte | `dom.adoc:102` | Los casos con comodín evitan la ambigüedad (9 y 11 partes base): T24b, T24c |
| PR-3 | No hay límite de longitud documentado para el nombre, el alias o la descripción | `org.adoc:36-52` | Explorado (X04, X05). Ver hallazgo H-2 |
| PR-4 | No se dice si la unicidad del nombre o del alias distingue mayúsculas | `org.adoc:41,44` | Explorado (X02, X06): las distingue |
| PR-5 | El tipo de membresía de quien acepta por **registro** no está documentado (solo el del IdP) | `mem.adoc:111-113` | No se fija como requisito. En D2 se observó `MANAGED` (H-9 de D2) |
| PR-6 | La documentación cita una ruta inexistente: `/admin/realms/{realm}/orgs/{orgId}/invitations` | `mem.adoc:183-186` | Se usa la ruta real `/organizations/{id}/invitations` (PC-3 de D2) |
| PR-7 | El registro por invitación "usa el flujo de autorregistro del realm", pero no se dice qué pasa si el realm tiene el registro deshabilitado | `mem.adoc:107-109` | Explorado (X17): el registro por invitación funciona igual |
