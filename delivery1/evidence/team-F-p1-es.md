# Entrega 1: Verificación a nivel de componente

**Software Quality 2026-II · Equipo F · Sistema bajo prueba: Keycloak**

Todas las cifras y todos los veredictos de este documento provienen de ejecuciones reales cuya salida está en `delivery1/results/`.
Cada sección indica el archivo de origen.
Las tablas de las secciones 5 y 7 y los anexos A y B se generan con `python -I delivery1/scripts/documento.py` a partir de esos archivos.

---

## 0. Objetivo y alcance

**Objetivo.**
Verificar, **a nivel de componente**, seis componentes del módulo *Organizations* de Keycloak en sus cuatro tiers (datos, lógica, API y UI).
Para cada uno: se enuncia su contrato, se derivan casos de prueba de ese contrato, se implementan y ejecutan **en aislamiento**, y se mide la adecuación de las pruebas con cobertura y mutación.

**Qué es una prueba de componente aquí.**
Cada componente se ejecuta solo.
Toda dependencia (otro componente, la base de datos, la sesión de Keycloak, el cliente HTTP, el router) se reemplaza por un doble cuya suposición sobre la dependencia real queda escrita (§6).
En el tier de datos el componente *es* el esquema (sus restricciones), así que se prueba contra PostgreSQL real con el esquema que crea Keycloak, dentro de transacciones que se deshacen.

**Qué queda dentro:**
- las restricciones de las tablas `ORG` y `ORG_DOMAIN`;
- las reglas de `OrganizationMemberValidator`;
- los endpoints `get/create` de `OrganizationsResource` y `get/delete/update` de `OrganizationResource`;
- la vista `DetailOrganization` de la consola de administración.

**Qué queda fuera, y por qué:**
- Interacciones entre componentes reales (integración: REST → JPA → BD), flujos de extremo a extremo con navegador (E2E) y atributos de calidad como rendimiento o seguridad bajo carga. Son niveles de prueba distintos y el enunciado los excluye (§2).
- Los endpoints de búsqueda y conteo (`search`, `getOrganizationCount`) y los subrecursos (miembros, invitaciones, IdP, grupos). No forman parte de los componentes seleccionados; aparecen en las cifras de clase completa y se declaran fuera de alcance en §8.

**Respuesta al feedback de la entrega anterior** (nota 2.0: "las pruebas no se ejecutaron; faltó claridad en objetivo y alcance; no se evidenció ejecución completa ni aislamiento"):
- Hay un comando único que ejecuta los cuatro tiers en Docker y da un veredicto por test: **114/114 PASS** (§7).
- Cada test se puso en rojo al menos una vez inyectando la falla que su contrato prohíbe: 114/114 (§7.4, anexo A).
- El aislamiento se demuestra: transacciones con `ROLLBACK` y 0 filas residuales; tests Java ejecutados en un contenedor **sin red**; UI con dobles inyectados por los contextos de la aplicación (§6).
- La causa raíz del "todo verde" anterior se reprodujo: con una falla inyectada, el runner antiguo reporta 4/4 tiers PASS, porque sus tiers eran `echo` (experimento FX-9, §7.4).

---

## 1. Equipo

**Equipo F.**
Integrantes: **[COMPLETAR: nombres completos de los integrantes]**

---

## 2. Sistema de software

**Keycloak** es un servidor de gestión de identidad y acceso de código abierto: inicio de sesión único, OIDC/SAML, federación de usuarios, intermediación de identidad (*identity brokering*) y consola de administración.
El módulo **Organizations** modela organizaciones dentro de un realm: miembros gestionados y no gestionados, dominios de correo, proveedores de identidad vinculados e invitaciones.

| Tier | Tecnología | Componentes de este trabajo |
|---|---|---|
| Datos | PostgreSQL 17.6; esquema gestionado con Liquibase (`model/jpa/.../META-INF/jpa-changelog-*.xml`) | Tablas `ORG`, `ORG_DOMAIN` |
| Lógica | Java 17 (compilado con JDK 21), SPI de validadores del *user profile* | `OrganizationMemberValidator` |
| API | Java / JAX-RS (RESTEasy) sobre Quarkus | `OrganizationsResource`, `OrganizationResource` |
| UI | React 18 + TypeScript, PatternFly 5, react-hook-form (`js/apps/admin-ui`) | `DetailOrganization` |

**Versión bajo prueba.**
- Repositorio: https://github.com/keycloak/keycloak, rama `main`.
- Commit **[`d22c7c587818ecf3517c349e9efa199b24623bbe`](https://github.com/keycloak/keycloak/tree/d22c7c587818ecf3517c349e9efa199b24623bbe)** (2026-11-26), versión `999.0.0-SNAPSHOT`.
- La copia local del equipo no tiene `.git`. El commit se identificó por **huella**: los árboles git de `services/src/main`, `model/jpa/src/main` y `js/apps/admin-ui/src` coinciden con un único commit upstream. Hay 0 archivos distintos; faltan solo 125 *dotfiles* y scripts ajenos a los módulos.
- El tier de datos usa el esquema que crea la imagen oficial `quay.io/keycloak/keycloak:26.8.0`. Su DDL de `ORG`/`ORG_DOMAIN` es idéntico al de los changelogs locales (§9, H-E1).
- Fuente: `results/version-bajo-prueba.md`, `results/huella-fuentes.txt` y `results/changelog-diff-imagen-vs-local.txt`.
- **Repositorio del equipo:** https://github.com/amvm6837/team-f-sq-2026, rama `feat-entrega_1`.

---

## 3. Componentes

**Riesgo.**
- **Criticidad:** el módulo controla la pertenencia a organizaciones, que es un límite de seguridad. Un error en el validador o en los permisos de la API deja entrar a usuarios con correo de otro dominio o permite operar sin autorización.
- **Frecuencia de cambio** (`results/frecuencia-cambio-upstream.txt`): en `keycloak/keycloak` entre 2026-06-01 y `d22c7c58` hubo 49 commits en `services/.../organization/` y 10 en `jpa-changelog-26.8.0.xml`. Este último agregó a `ORG_DOMAIN` las columnas `REALM_ID`, `IDP_ID` y `AUTO_REDIRECT` y sus FKs, con un *fix* posterior de migración (`9da3ba79`).

| Tier | Tipo | Componente | Ubicación en el código | Dependencias | Razón de la selección (riesgo) |
|---|---|---|---|---|---|
| Datos | Restricciones de esquema | `ORG` | `model/jpa/src/main/resources/META-INF/jpa-changelog-25.0.0.xml` (`25.0.0-org`), `26.0.0.xml` (`org-alias`, `org-redirect-url`) | Ninguna FK saliente (H-D1) | Unicidad de nombre/alias **por realm** y de grupo: una regla mal aplicada mezcla organizaciones de distintos realms. Lo referencian 4 FKs |
| Datos | Restricciones de esquema | `ORG_DOMAIN` | `jpa-changelog-25.0.0.xml`, `jpa-changelog-26.8.0.xml` (`org-domain-*`) | `ORG` (FK CASCADE), `IDENTITY_PROVIDER` (FK SET NULL) | Esquema recién migrado en 26.8.0 (10 commits en 6 meses); un dominio pertenece a una sola org por realm; reglas de borrado en cascada |
| Lógica | Regla de negocio (validador) | `OrganizationMemberValidator` | `services/src/main/java/org/keycloak/organization/validator/OrganizationMemberValidator.java` | `Organizations.*` (estáticos), `OrganizationModel`, `KeycloakSession`, validador de email, `Profile` | Límite de seguridad (dominio de correo de miembros gestionados y del flujo de broker); 36 ramas; cambió con *Multi-IdP for orgs* (`8fb918b2`, 2026-08-25) |
| API | Manejador REST | `OrganizationsResource` (`get(orgId)`, `create`) | `services/.../organization/admin/resource/OrganizationsResource.java` | `OrganizationProvider`, `AdminPermissionEvaluator`, `AdminEventBuilder`, mapeadores | Punto de entrada de la API de organizaciones: autorización, 404 frente a 403 (no revelar existencia) y validación de URL; 3 commits en 6 meses |
| API | Manejador REST | `OrganizationResource` (`get`, `delete`, `update`) | mismo paquete | Las mismas | Operaciones destructivas (borrar, renombrar) con permiso `manage`; su contrato de autorización depende de una precondición documentada solo en un comentario (H-A0, ver `aa5623e2`) |
| UI | Vista React | `DetailOrganization` | `js/apps/admin-ui/src/organizations/DetailOrganization.tsx` | Cliente admin, `useAlerts`, `useFetch`, router, i18n, contextos de realm/acceso | Formulario asíncrono con carga, guardado, error y pestañas condicionadas por permisos; cambió con *Multi-IdP for orgs* (`ffc54c60`) |

---

## 4. Contratos

**Fuentes.**
- **[Changelog]**: Liquibase.
- **[Catálogo]**: PostgreSQL migrado, verificado en `results/schema-check.txt` (25/25).
- **[Doc]**: guía oficial `docs/documentation/server_admin/topics/organizations/*.adoc`.
- **[OpenAPI]**: anotaciones `@APIResponse`.
- **[Comentario]**: Javadoc o comentario del código.
- **[Código]**.
- **[Suposición]**: deducido solo del código.

### 4.1 `ORG` y `ORG_DOMAIN`

| Tipo | Enunciado | Fuente |
|---|---|---|
| Invariante | `ORG`: PK `ID`; `ENABLED`, `REALM_ID`, `GROUP_ID`, `NAME`, `ALIAS` NOT NULL; `NAME`/`ALIAS` ≤ 255, `DESCRIPTION` ≤ 4000, `REDIRECT_URL` ≤ 2048 | [Changelog] 25.0.0-org, 26.0.0; [Catálogo] |
| Invariante | Únicos `UK_ORG_NAME (REALM_ID, NAME)`, `UK_ORG_ALIAS (REALM_ID, ALIAS)`, `UK_ORG_GROUP (GROUP_ID)` | [Changelog]; [Catálogo] |
| Invariante | `ORG_DOMAIN`: PK **compuesta** `(ID, NAME)`; NOT NULL en `ID`, `NAME`, `VERIFIED`, `ORG_ID`, `REALM_ID`, `AUTO_REDIRECT`; `NAME` ≤ 255 | [Changelog] 25.0.0-org, 26.8.0; [Catálogo] |
| Invariante | Único `UK_ORG_DOMAIN_REALM_NAME (REALM_ID, NAME)`: un dominio pertenece a una sola org por realm | [Changelog] 26.8.0; [Doc] `managing-domains.adoc` ("each domain belongs to exactly one organization") |
| Postcondición | Si se omite `AUTO_REDIRECT`, vale `false` | [Changelog] 26.8.0 (`defaultValueBoolean="false"`) |
| Excepcional | `ORG_ID` inexistente → 23503; borrar la org borra sus dominios (**CASCADE**) | [Changelog] 26.8.0-org-domain-add-org-fk |
| Excepcional | `IDP_ID` inexistente → 23503; borrar el IdP deja el dominio con `IDP_ID` NULL (**SET NULL**) | [Changelog] 26.8.0-org-domain-add-idp-fk |
| (Ausencia) | `ORG.REALM_ID`/`GROUP_ID` sin FK; no se exige que `ORG_DOMAIN.REALM_ID` coincida con el realm de su org | [Catálogo] (hallazgos H-D1, H-D2) |

### 4.2 `OrganizationMemberValidator`

Estímulo: `validate(valor, "email", UserProfileAttributeValidationContext, config)`, tal como lo invoca el *user profile*.

| Tipo | Enunciado | Fuente |
|---|---|---|
| Pre | El contexto es un `UserProfileAttributeValidationContext` (el código hace un cast) | [Código] **[Suposición]** |
| Post (omisión) | Sin org resuelta, o con usuario no miembro fuera de `IDP_REVIEW`, o con atributo distinto de `email`, no se agrega ningún error | [Comentario] l. 66; [Código] **[Suposición]** |
| Post | Email en blanco (`null`, `""` o espacios) → **un** error `organization-member-validator` / `Email not set` | [Código] **[Suposición]** |
| Post | Formato inválido → ningún error propio; delega en el validador de email | [Código] **[Suposición]** |
| Post | Miembro **no gestionado** → no se valida el dominio | [Comentario] l. 114 |
| Post | **Gestionado** → dominios esperados = dominios de la org vinculados a sus IdP *home*. Si no hay IdP home o dominios esperados, no hay error | [Doc] `managing-domains.adoc` ("When no domain is assigned, members are not validated against domain restrictions"); [Código] |
| Post | `IDP_REVIEW` → dominios esperados = los vinculados al IdP del flujo de broker. Sin contexto, con el IdP no vinculado o sin dominios, no hay error | [Comentario] l. 151, 166; [Código] |
| Excepcional | Dominio que no coincide → **un** error `Email domain does not match any domain from the organization` | [Doc] `managing-domains.adoc` ("enforce that users are not allowed to use a domain in their emails other than those associated with an organization"); mensaje: [Código] |
| Post | `user == null` (registro): email en blanco da error; el dominio no se valida (`isManaged(null)` es falso) | [Código] **[Suposición]** |
| Post | Lista de valores vacía → 0 errores (`AbstractSimpleValidator` no llama a `doValidate`) | [Código] **[Suposición]** |
| Post | `isSupported` ⇔ la feature `ORGANIZATION` está habilitada; `getId()` = `organization-member-validator` | [Código] |

### 4.3 `OrganizationsResource` y `OrganizationResource`

| Operación | Enunciado | Fuente |
|---|---|---|
| `get(orgId)` | Feature deshabilitada o sin proveedor → 404 "Organizations not enabled for this realm." si el llamador puede consultar; si no, 403 | [Código] `Organizations.checkEnabled` |
| `get(orgId)` | `orgId` en blanco → 400 "Id cannot be null." | [Código] |
| `get(orgId)` | No existe → 404 "Organization not found." si puede consultar; si no, **403**, para no revelar si existe | [Código] **[Suposición]** sobre la intención |
| `get(orgId)` | Existe sin permiso de ver → 403. Existe con permiso → fija la org en la sesión y devuelve su `OrganizationResource` | [Código] |
| `create(rep)` | Sin `manage` → 403; feature deshabilitada → 404; `rep` nula → 400 "Organization cannot be null."; URL inválida → 400 | [OpenAPI] 201/400/403; [Código] |
| `create(rep)` | Duplicado (`ModelDuplicateException`) → **409**; `ModelValidationException` → 400 con su mensaje | [Código] (el 409 no está en [OpenAPI], H-A2) |
| `create(rep)` | Éxito → 201, `Location = <colección>/<id>`, `rep.id = id`, evento admin `CREATE` | [OpenAPI] 201; [Código] |
| `OrganizationResource.get()` | **Precondición:** el llamador ya pasó por `OrganizationsResource.get(orgId)`, que aplica `requireView`. `get()` no evalúa permisos | [Comentario] Javadoc de `get()` |
| `delete()` | Sin `manage` → 403; `remove` = true → 204 y evento `DELETE`; `remove` = false → 400 "organization couldn't be deleted" | [OpenAPI] 204/400/403; [Código] |
| `update(rep)` | Sin `manage` → 403; renombrar a un nombre existente (búsqueda exacta) → 409; mismo nombre → no consulta duplicados; URL inválida o `ModelValidationException` → 400; éxito → 204 y evento `UPDATE` | [OpenAPI] 204/400/403/409; [Código] |
| Invariante | En los caminos de error **no** se emite evento de administración | [Código] **[Suposición]** |
| URL de redirección | Válida si es nula, vacía o absoluta con esquema `http`/`https`; `OrganizationsValidation.validateUrl` con `UriValidator` | [Código] |

### 4.4 `DetailOrganization`

| Tipo | Enunciado | Fuente |
|---|---|---|
| Pre | Se monta en la ruta `/:realm/organizations/:id/:tab/*` | [Código] `routes/EditOrganization.tsx` |
| Post | Al montarse llama a `findOne({ id })` con el `id` de la ruta y muestra nombre, alias y descripción | [Código] **[Suposición]** sobre lo visible |
| Excepcional | Org inexistente → el error `notFound` llega al `ErrorBoundary`; el usuario ve una alerta `notFound` con *reload* y no ve el formulario | [Código] `ui-shared/useFetch.ts`, `ErrorBoundary.tsx`, `admin-ui/App.tsx`, `ErrorRenderer.tsx` |
| Post | Guardar con éxito → `updateById({ id }, convertToOrg(valores))` y alerta `organizationSaveSuccess` | [Código] l. 55-59 |
| Excepcional | Guardar falla → `addError("organizationSaveError", error)` y ninguna alerta de éxito | [Código] l. 60-62 |
| Estados | Cargado (*save* deshabilitado) → editado (*save* habilitado) → *reset* (valores cargados, *save* deshabilitado). Habilitada → deshabilitar en la cabecera → confirmar (guarda `enabled=false`) o cancelar (no guarda) | [Código] `FormSubmitButton` (`isDirty`), `DetailOraganzationHeader.tsx` **[Suposición]** |
| Invariante | Pestañas settings, domains, attributes, members, groups e identityProviders siempre visibles; *adminEvents* solo si `adminEventsEnabled && hasAccess("view-events")` | [Código] l. 197-198 |

---

## 5. Diseño de pruebas

Los casos se derivaron de los contratos de §4 antes de implementarlos.

| Técnica | Dónde se aplica |
|---|---|
| **EP + BVA** | Datos: clases válidas e inválidas y longitudes 255/256, 2048/2049, 4000/4001. Lógica: email `null`/`""`/espacios/lista vacía. API: `orgId` en blanco; URL `null`/`""`/http/https/ftp/relativa/malformada |
| **Tabla de decisión** | Unicidad de nombre (mismo realm × mismo nombre) y de alias en `ORG`; unicidad de dominio por realm; las ramas del validador (org × miembro × contexto × gestionado × dominio); permisos × existencia en la API; eventos × permiso para las pestañas de la UI |
| **Transición de estados** | UI: cargado → editado → *reset*; habilitada → deshabilitar → confirmar/cancelar |
| **Excepcionales** | Cada componente tiene casos `EX-*`: NOT NULL, FK, borrado en cascada o *set null*, formato inválido, 400/403/404/409, recurso sin sesión, fallo de guardado, org inexistente |
| **Caracterización (CAR)** | Fija un comportamiento observado que es un hallazgo (§9), para que un cambio futuro lo haga visible |

Los casos del validador que verifican que *no* hay validación (DT-3.1/3.2/3.3) parten del mismo arranque que DT-3.7, que **sí** produce error, y cambian una sola condición.
Así, cada caso tiene un arranque distinto que produce exactamente su condición.

**Tabla de casos (114).** Generada desde `delivery1/scripts/casos.py`.

<!-- INICIO:TABLA-CASOS -->
| ID | Tier | Componente | Condición | Técnica | Entradas | Resultado esperado |
|---|---|---|---|---|---|---|
| <span style="white-space:nowrap">EP-1.1</span> | datos | ORG | Fila válida completa | EP | todas las columnas con valores válidos | aceptada; valores guardados tal cual |
| <span style="white-space:nowrap">EP-1.2</span> | datos | ORG | Opcionales omitidos | EP | sin DESCRIPTION ni REDIRECT_URL | aceptada; ambos NULL |
| <span style="white-space:nowrap">EX-1.1</span> | datos | ORG | Falta NAME | EP inválida / EX | NAME = NULL | rechazo 23502 |
| <span style="white-space:nowrap">EX-1.2</span> | datos | ORG | Falta ALIAS | EP inválida / EX | ALIAS = NULL | rechazo 23502 |
| <span style="white-space:nowrap">EX-1.3</span> | datos | ORG | Falta REALM_ID | EP inválida / EX | REALM_ID = NULL | rechazo 23502 |
| <span style="white-space:nowrap">EX-1.4</span> | datos | ORG | Falta GROUP_ID | EP inválida / EX | GROUP_ID = NULL | rechazo 23502 |
| <span style="white-space:nowrap">EX-1.5</span> | datos | ORG | Falta ENABLED | EP inválida / EX | ENABLED = NULL | rechazo 23502 |
| <span style="white-space:nowrap">BV-1.1</span> | datos | ORG | Longitud de NAME en el límite | BVA | NAME de 255 caracteres | aceptada; longitud 255 |
| <span style="white-space:nowrap">BV-1.2</span> | datos | ORG | Longitud de NAME sobre el límite | BVA | NAME de 256 caracteres | rechazo 22001 |
| <span style="white-space:nowrap">BV-1.3</span> | datos | ORG | Longitud de REDIRECT_URL en el límite | BVA | REDIRECT_URL de 2048 | aceptada; longitud 2048 |
| <span style="white-space:nowrap">BV-1.4</span> | datos | ORG | Longitud de REDIRECT_URL sobre el límite | BVA | REDIRECT_URL de 2049 | rechazo 22001 |
| <span style="white-space:nowrap">BV-1.5</span> | datos | ORG | Longitud de DESCRIPTION en el límite | BVA | DESCRIPTION de 4000 | aceptada; longitud 4000 |
| <span style="white-space:nowrap">BV-1.6</span> | datos | ORG | Longitud de DESCRIPTION sobre el límite | BVA | DESCRIPTION de 4001 | rechazo 22001 |
| <span style="white-space:nowrap">DT-1.1</span> | datos | ORG | Unicidad del nombre: mismo realm y mismo nombre | DT | 2ª org (realm A, 'Acme') con alias y grupo propios | rechazo 23505 uk_org_name |
| <span style="white-space:nowrap">DT-1.2</span> | datos | ORG | Mismo realm, otro nombre | DT | 2ª org (realm A, 'Globex') | aceptada; 2 orgs en el realm |
| <span style="white-space:nowrap">DT-1.3</span> | datos | ORG | Otro realm, mismo nombre | DT | 2ª org (realm B, 'Acme') | aceptada |
| <span style="white-space:nowrap">DT-1.4</span> | datos | ORG | Otro realm, otro nombre | DT | 2ª org (realm B, 'Globex') | aceptada |
| <span style="white-space:nowrap">DT-1.5</span> | datos | ORG | Unicidad del alias: mismo realm | DT | 2ª org (realm A, alias 'acme', otro nombre) | rechazo 23505 uk_org_alias |
| <span style="white-space:nowrap">DT-1.6</span> | datos | ORG | Mismo alias en otro realm | DT | 2ª org (realm B, alias 'acme') | aceptada |
| <span style="white-space:nowrap">EX-1.6</span> | datos | ORG | Grupo compartido entre orgs | EX | 2ª org con el mismo GROUP_ID (otro realm) | rechazo 23505 uk_org_group |
| <span style="white-space:nowrap">EX-1.7</span> | datos | ORG | ID repetido | EX | 2ª org con el mismo ID | rechazo 23505 ORG_pkey |
| <span style="white-space:nowrap">EX-1.8</span> | datos | ORG | REALM_ID y GROUP_ID inexistentes | CAR | realm/grupo que no existen | aceptada (no hay FK) [H-D1] |
| <span style="white-space:nowrap">EP-2.1</span> | datos | ORG_DOMAIN | Dominio completo de una org existente | EP | fila completa con IdP vinculado y AUTO_REDIRECT=true | aceptada tal cual |
| <span style="white-space:nowrap">EP-2.2</span> | datos | ORG_DOMAIN | Default de AUTO_REDIRECT | EP | sin AUTO_REDIRECT ni IDP_ID | aceptada; AUTO_REDIRECT=false, IDP_ID NULL |
| <span style="white-space:nowrap">BV-2.1</span> | datos | ORG_DOMAIN | Longitud de NAME en el límite | BVA | NAME de 255 | aceptada |
| <span style="white-space:nowrap">BV-2.2</span> | datos | ORG_DOMAIN | Longitud de NAME sobre el límite | BVA | NAME de 256 | rechazo 22001 |
| <span style="white-space:nowrap">EX-2.1</span> | datos | ORG_DOMAIN | Falta NAME | EP inválida / EX | NAME = NULL | rechazo 23502 |
| <span style="white-space:nowrap">EX-2.2</span> | datos | ORG_DOMAIN | Falta VERIFIED | EP inválida / EX | VERIFIED = NULL | rechazo 23502 |
| <span style="white-space:nowrap">EX-2.3</span> | datos | ORG_DOMAIN | Falta ORG_ID | EP inválida / EX | ORG_ID = NULL | rechazo 23502 (antes que la FK) |
| <span style="white-space:nowrap">EX-2.4</span> | datos | ORG_DOMAIN | Falta REALM_ID | EP inválida / EX | REALM_ID = NULL | rechazo 23502 |
| <span style="white-space:nowrap">EX-2.5</span> | datos | ORG_DOMAIN | AUTO_REDIRECT NULL explícito | EX | AUTO_REDIRECT = NULL | rechazo 23502 (el default solo aplica si se omite) |
| <span style="white-space:nowrap">EX-2.6</span> | datos | ORG_DOMAIN | Org inexistente | EX | ORG_ID que no existe | rechazo 23503 fk_org_domain_org |
| <span style="white-space:nowrap">EX-2.7</span> | datos | ORG_DOMAIN | IdP inexistente | EX | IDP_ID que no existe | rechazo 23503 fk_org_domain_idp |
| <span style="white-space:nowrap">DT-2.1</span> | datos | ORG_DOMAIN | Mismo dominio, misma org y realm | DT | 'acme.com' dos veces en la org A1 | rechazo 23505 uk_org_domain_realm_name |
| <span style="white-space:nowrap">DT-2.2</span> | datos | ORG_DOMAIN | Mismo dominio, otra org del mismo realm | DT | 'acme.com' en A1 y en A2 (realm A) | rechazo 23505 uk_org_domain_realm_name |
| <span style="white-space:nowrap">DT-2.3</span> | datos | ORG_DOMAIN | Mismo dominio en otro realm | DT | 'acme.com' en A1 (realm A) y B1 (realm B) | aceptada |
| <span style="white-space:nowrap">EX-2.8</span> | datos | ORG_DOMAIN | Borrar una org con dominios | EX | DELETE de la org A1 con 2 dominios | aceptado; borra en cascada solo sus dominios |
| <span style="white-space:nowrap">EX-2.9</span> | datos | ORG_DOMAIN | Borrar el IdP vinculado | EX | DELETE del IdP | aceptado; el dominio queda con IDP_ID NULL |
| <span style="white-space:nowrap">EX-2.10</span> | datos | ORG_DOMAIN | Realm del dominio distinto del de su org | CAR | dominio de A1 con REALM_ID = realm B | aceptada (sin restricción de coherencia) [H-D2] |
| <span style="white-space:nowrap">EX-2.11</span> | datos | ORG_DOMAIN | Mismo ID y NAME (otro realm) | EX | ('sqt-dom-1','acme.com') repetido en realm B | rechazo 23505 ORG_DOMAIN_pkey |
| <span style="white-space:nowrap">EX-2.12</span> | datos | ORG_DOMAIN | Mismo ID con otro NAME | CAR | ('sqt-dom-1','acme.org') | aceptada (PK compuesta) [H-D3] |
| <span style="white-space:nowrap">EX-2.13</span> | datos | ORG_DOMAIN | Falta ID | EP inválida / EX | ID = NULL | rechazo 23502 |
| <span style="white-space:nowrap">DT-3.1</span> | lógica | OrganizationMemberValidator | Org no resuelta | DT | arranque de DT-3.7 con resolveOrganization = null | 0 errores; el validador de email no se invoca |
| <span style="white-space:nowrap">DT-3.2</span> | lógica | OrganizationMemberValidator | Usuario no miembro, contexto ≠ IDP_REVIEW | DT | arranque de DT-3.7 con isMember = false | 0 errores |
| <span style="white-space:nowrap">DT-3.3</span> | lógica | OrganizationMemberValidator | Atributo distinto de email | DT | arranque de DT-3.7 con inputHint = firstName | 0 errores |
| <span style="white-space:nowrap">EP-3.1</span> | lógica | OrganizationMemberValidator | Email nulo | EP | valor null | exactamente 1 error 'Email not set' |
| <span style="white-space:nowrap">BV-3.1</span> | lógica | OrganizationMemberValidator | Email vacío (longitud 0) | BVA | "" | exactamente 1 error 'Email not set' |
| <span style="white-space:nowrap">BV-3.2</span> | lógica | OrganizationMemberValidator | Email de solo espacios | BVA | "   " | exactamente 1 error 'Email not set' |
| <span style="white-space:nowrap">BV-3.3</span> | lógica | OrganizationMemberValidator | Lista de valores vacía | BVA / CAR | List.of() | 0 errores (doValidate no se ejecuta) |
| <span style="white-space:nowrap">EX-3.1</span> | lógica | OrganizationMemberValidator | Formato de email inválido | EX | 'ana.globex.com' (validador de email: inválido) | solo el error del validador de email; 0 de organization-member-validator |
| <span style="white-space:nowrap">DT-3.4</span> | lógica | OrganizationMemberValidator | Miembro no gestionado | DT | isManaged = false, dominio ajeno | 0 errores; no se buscan IdP home |
| <span style="white-space:nowrap">DT-3.5</span> | lógica | OrganizationMemberValidator | Gestionado sin IdP home | DT | resolveHomeBroker = [] | 0 errores |
| <span style="white-space:nowrap">DT-3.6</span> | lógica | OrganizationMemberValidator | Gestionado, dominio de su IdP home | DT | home idp-a, email @acme.com (acme→idp-a) | 0 errores |
| <span style="white-space:nowrap">DT-3.7</span> | lógica | OrganizationMemberValidator | Gestionado, dominio de la org pero de otro IdP | DT | home idp-a, email @globex.com (globex→idp-b) | exactamente 1 error de dominio |
| <span style="white-space:nowrap">DT-3.12</span> | lógica | OrganizationMemberValidator | Gestionado, dominio ajeno a la org | DT | home idp-a, email @other.com | exactamente 1 error de dominio |
| <span style="white-space:nowrap">DT-3.13</span> | lógica | OrganizationMemberValidator | Gestionado, IdP home sin dominios | DT | home idp-c (sin dominios) | 0 errores |
| <span style="white-space:nowrap">DT-3.16</span> | lógica | OrganizationMemberValidator | Gestionado, dominio de la org sin IdP | DT / CAR | email @plain.com (plain sin IdP) | 1 error de dominio [H-L1] |
| <span style="white-space:nowrap">DT-3.8</span> | lógica | OrganizationMemberValidator | IDP_REVIEW sin contexto de broker | DT | session.getAttribute(broker) = null | 0 errores |
| <span style="white-space:nowrap">DT-3.9</span> | lógica | OrganizationMemberValidator | IDP_REVIEW, IdP no vinculado | DT | org vinculada solo a idp-b; broker idp-a | 0 errores |
| <span style="white-space:nowrap">DT-3.10</span> | lógica | OrganizationMemberValidator | IDP_REVIEW, vinculado, coincide | DT | broker idp-a, email @acme.com | 0 errores |
| <span style="white-space:nowrap">DT-3.11</span> | lógica | OrganizationMemberValidator | IDP_REVIEW, vinculado, no coincide (aún no miembro) | DT | broker idp-a, email @globex.com, isMember = false | 1 error de dominio |
| <span style="white-space:nowrap">DT-3.14</span> | lógica | OrganizationMemberValidator | IDP_REVIEW, vinculado, sin dominios para el IdP | DT | org solo con globex (idp-b) | 0 errores |
| <span style="white-space:nowrap">DT-3.15</span> | lógica | OrganizationMemberValidator | Usuario null (registro), dominio ajeno | DT | user = null, REGISTRATION | 0 errores (no se valida dominio) |
| <span style="white-space:nowrap">EP-3.4</span> | lógica | OrganizationMemberValidator | Usuario null (registro), email en blanco | EP | user = null, "" | 1 error 'Email not set' |
| <span style="white-space:nowrap">EP-3.2</span> | lógica | OrganizationMemberValidator | Feature ORGANIZATION deshabilitada | EP | Profile.isFeatureEnabled = false | isSupported = false |
| <span style="white-space:nowrap">EP-3.3</span> | lógica | OrganizationMemberValidator | Feature ORGANIZATION habilitada | EP | Profile.isFeatureEnabled = true | isSupported = true |
| <span style="white-space:nowrap">EP-3.5</span> | lógica | OrganizationMemberValidator | Identificador del validador | EP | getId() | 'organization-member-validator' = ID |
| <span style="white-space:nowrap">EX-5.1</span> | API | OrganizationsResource | get(orgId) con organizaciones deshabilitadas, puede consultar | EX | isEnabled = false, canQuery = true | 404 'Organizations not enabled for this realm.' |
| <span style="white-space:nowrap">EX-5.2</span> | API | OrganizationsResource | get(orgId) con organizaciones deshabilitadas, no puede consultar | EX | isEnabled = false, canQuery = false | 403 |
| <span style="white-space:nowrap">BV-5.1</span> | API | OrganizationsResource | orgId nulo | BVA | null | 400 'Id cannot be null.' |
| <span style="white-space:nowrap">BV-5.2</span> | API | OrganizationsResource | orgId vacío | BVA | "" | 400 'Id cannot be null.' |
| <span style="white-space:nowrap">BV-5.3</span> | API | OrganizationsResource | orgId de solo espacios | BVA | "   " | 400 'Id cannot be null.' |
| <span style="white-space:nowrap">DT-5.1</span> | API | OrganizationsResource | Org inexistente, puede consultar | DT | getById = null, canQuery = true | 404 'Organization not found.' |
| <span style="white-space:nowrap">DT-5.2</span> | API | OrganizationsResource | Org inexistente, no puede consultar | DT | getById = null, canQuery = false | 403 (no revela existencia) |
| <span style="white-space:nowrap">DT-5.3</span> | API | OrganizationsResource | Org existente sin permiso de ver | DT | requireView lanza Forbidden | 403; no se fija en el contexto |
| <span style="white-space:nowrap">DT-5.4</span> | API | OrganizationsResource | Org existente con permiso | DT | getById = org | setOrganization(org); el recurso representa esa org |
| <span style="white-space:nowrap">EX-5.5</span> | API | OrganizationsResource | Recurso construido sin sesión | EX | new OrganizationsResource(null, …).get('org-1') | 404 'Organizations not enabled for this realm.' |
| <span style="white-space:nowrap">DT-5.5</span> | API | OrganizationsResource | create sin permiso de administrar | DT | requireManage lanza Forbidden | 403; no se crea; sin evento |
| <span style="white-space:nowrap">EX-5.6</span> | API | OrganizationsResource | create con organizaciones deshabilitadas | EX | isEnabled = false, canQuery = true | 404; no se crea; sin evento |
| <span style="white-space:nowrap">EX-5.3</span> | API | OrganizationsResource | create con representación nula | EX | rep = null | 400 'Organization cannot be null.' |
| <span style="white-space:nowrap">DT-5.6</span> | API | OrganizationsResource | create duplicado | DT | provider.create lanza ModelDuplicateException | 409 con el mensaje; sin evento |
| <span style="white-space:nowrap">EX-5.4</span> | API | OrganizationsResource | create rechazado por el modelo | EX | toModel lanza ModelValidationException | 400 con el mensaje; sin evento |
| <span style="white-space:nowrap">DT-5.7</span> | API | OrganizationsResource | create válido | DT | rep válida; create devuelve org-1 | 201; Location …/org-1; rep.id = org-1; evento CREATE |
| <span style="white-space:nowrap">BV-5.4</span> | API | OrganizationsResource | redirectUrl nula | BVA | null | 201 |
| <span style="white-space:nowrap">BV-5.5</span> | API | OrganizationsResource | redirectUrl vacía | BVA | "" | 201 |
| <span style="white-space:nowrap">BV-5.6</span> | API | OrganizationsResource | redirectUrl http | BVA | http://acme.example | 201 |
| <span style="white-space:nowrap">BV-5.7</span> | API | OrganizationsResource | redirectUrl https con query | BVA | https://acme.example/home?x=1 | 201 |
| <span style="white-space:nowrap">BV-5.8</span> | API | OrganizationsResource | redirectUrl con esquema no permitido | BVA | ftp://acme.example | 400 'Organization redirect URL is not valid.' |
| <span style="white-space:nowrap">BV-5.9</span> | API | OrganizationsResource | redirectUrl relativa | BVA | acme.example/home | 400 'Organization redirect URL is not valid.' |
| <span style="white-space:nowrap">BV-5.10</span> | API | OrganizationsResource | redirectUrl malformada | BVA | http://acme example | 400 'Organization redirect URL is not valid.' |
| <span style="white-space:nowrap">DT-4.1</span> | API | OrganizationResource | get() sin evaluar permisos (precondición) | DT | org existente | representación completa; 0 interacciones con auth.orgs() |
| <span style="white-space:nowrap">EX-4.4</span> | API | OrganizationResource | Recurso construido sin sesión | EX | new OrganizationResource(null, org, …).get() | devuelve la representación |
| <span style="white-space:nowrap">DT-4.2</span> | API | OrganizationResource | delete sin permiso | DT | requireManage(org) lanza Forbidden | 403; no remove; sin evento |
| <span style="white-space:nowrap">DT-4.3</span> | API | OrganizationResource | delete exitoso | DT | remove(org) = true | 204; remove 1 vez; evento DELETE |
| <span style="white-space:nowrap">DT-4.4</span> | API | OrganizationResource | delete que el proveedor no realiza | DT | remove(org) = false | 400 'organization couldn't be deleted'; sin evento |
| <span style="white-space:nowrap">DT-4.5</span> | API | OrganizationResource | update sin permiso | DT | requireManage(org) lanza Forbidden | 403; sin consulta de duplicados; sin evento |
| <span style="white-space:nowrap">DT-4.6</span> | API | OrganizationResource | update a un nombre existente | DT | name 'Globex' ya existe | 409 'A organization with the same name already exists.' |
| <span style="white-space:nowrap">DT-4.7</span> | API | OrganizationResource | update a un nombre libre | DT | name 'Globex' libre | busca duplicado exacto; 204; evento UPDATE |
| <span style="white-space:nowrap">DT-4.8</span> | API | OrganizationResource | update sin cambiar el nombre | DT | name 'Acme' (igual) | no busca duplicados; 204; evento UPDATE |
| <span style="white-space:nowrap">EX-4.1</span> | API | OrganizationResource | update con URL inválida | EX | redirectUrl ftp://… | 400 'Organization redirect URL is not valid.' |
| <span style="white-space:nowrap">EX-4.2</span> | API | OrganizationResource | update rechazado por el modelo | EX | toModel lanza ModelValidationException | 400 con el mensaje; sin evento |
| <span style="white-space:nowrap">EX-4.3</span> | API | OrganizationResource | update con representación nula | CAR | rep = null | NullPointerException (no 400) [H-A1] |
| <span style="white-space:nowrap">EP-6.1</span> | UI | DetailOrganization | La org carga | EP | ruta /acme-realm/organizations/org-42/settings | findOne({id:'org-42'}); formulario con nombre, alias y descripción |
| <span style="white-space:nowrap">EX-6.1</span> | UI | DetailOrganization | La org no existe | EX | findOne → undefined | alerta 'notFound' + 'reload'; sin formulario |
| <span style="white-space:nowrap">EP-6.2</span> | UI | DetailOrganization | Guardar con éxito | EP | editar descripción → save | updateById({id}, convertToOrg(valores)) 1 vez; alerta de éxito |
| <span style="white-space:nowrap">EX-6.2</span> | UI | DetailOrganization | Guardar falla | EX | updateById rechaza | addError('organizationSaveError', error); sin alerta de éxito |
| <span style="white-space:nowrap">ST-6.1</span> | UI | DetailOrganization | Reset tras editar | ST | cargado → editado → reset | vuelve a los valores cargados; save deshabilitado |
| <span style="white-space:nowrap">ST-6.2</span> | UI | DetailOrganization | Recién cargado, sin cambios | ST | cargado → clic en save | save deshabilitado; no llama a updateById |
| <span style="white-space:nowrap">ST-6.3</span> | UI | DetailOrganization | Deshabilitar desde la cabecera y confirmar | ST | habilitada → switch → confirmar | updateById con enabled = false |
| <span style="white-space:nowrap">ST-6.4</span> | UI | DetailOrganization | Deshabilitar desde la cabecera y cancelar | ST | habilitada → switch → cancelar | no guarda; sigue habilitada |
| <span style="white-space:nowrap">DT-6.1</span> | UI | DetailOrganization | Eventos habilitados y permiso view-events | DT | (sí, sí) | 7 pestañas, incluida adminEvents |
| <span style="white-space:nowrap">DT-6.2</span> | UI | DetailOrganization | Eventos habilitados sin permiso | DT | (sí, no) | 6 pestañas fijas |
| <span style="white-space:nowrap">DT-6.3</span> | UI | DetailOrganization | Eventos deshabilitados con permiso | DT | (no, sí) | 6 pestañas fijas |
| <span style="white-space:nowrap">DT-6.4</span> | UI | DetailOrganization | Eventos deshabilitados sin permiso | DT | (no, no) | 6 pestañas fijas |
<!-- FIN:TABLA-CASOS -->

---

## 6. Aislamiento

### 6.1 Datos (`ORG`, `ORG_DOMAIN`)

| Dependencia | Tratamiento | Suposición |
|---|---|---|
| PostgreSQL con el esquema real | **No se dobla**: es el componente bajo prueba. Contenedor `kc-db` (17.6), con el esquema creado por Liquibase de Keycloak 26.8.0 | El DDL de la imagen coincide con los changelogs locales (`results/changelog-diff-imagen-vs-local.txt`) |
| Realms y grupos referenciados | Valores literales (`sqt-realm-a`…): no hay FK, así que no hace falta crearlos | — |
| Proveedor de identidad | *Fake* mínimo: fila con `INTERNAL_ID` y `ENABLED`, creada dentro del caso | `IDENTITY_PROVIDER` solo exige esas columnas ([Catálogo]) |
| Otros casos y datos previos | Una transacción por suite que termina en `ROLLBACK`; cada caso entre `SAVEPOINT` y `ROLLBACK TO SAVEPOINT`. La suite exige 0 filas `sqt-%` antes y lo verifica después | — |

**No determinismo:** no hay reloj, aleatoriedad ni dependencia del orden.
Dos corridas seguidas dieron veredictos idénticos y 0 filas residuales (`results/sql-tests.txt`).

### 6.2 Lógica (`OrganizationMemberValidator`)

| Dependencia | Doble | Suposición |
|---|---|---|
| `UserProfileAttributeValidationContext` | **Objeto real** | Ninguna: solo acumula errores; el oráculo lee ese conjunto |
| `AttributeContext`, `KeycloakSession`, `UserModel`, `OrganizationModel`, `BrokeredIdentityContext` | Mocks de Mockito 5.21.0 | `isMember`, `isManaged`, `getDomains` y `getIdentityProviders` son coherentes; cada llamada devuelve un `Stream` nuevo |
| `Organizations.resolveOrganization`, `resolveHomeBroker`, `getMatchingDomain` (estáticos) | `mockStatic`, que se cierra en `@AfterEach` | `getMatchingDomain(d, org)` devuelve el dominio de la org cuyo nombre es `d`, o null |
| `BuiltinValidators.emailValidator()` (estático) | `mockStatic` que devuelve un `EmailValidator` falso | Con un email inválido agrega su propio error (id `email`) |
| `Profile.isFeatureEnabled` | `mockStatic` | — |

### 6.3 API (`OrganizationsResource`, `OrganizationResource`)

| Dependencia | Doble | Suposición |
|---|---|---|
| `KeycloakSession`, `KeycloakContext`, `KeycloakUriInfo` | Mocks | La sesión entrega el proveedor y el contexto; la ruta de la colección es fija |
| `OrganizationProvider` | Mock | `isEnabled`, `create`, `getById`, `remove` y `getAllStream` se configuran por caso |
| `AdminPermissionEvaluator.orgs()` | Mock explícito | Los `require*` son `void` y señalan la falta de permiso lanzando `ForbiddenException` |
| `AdminEventBuilder` | Mock con `RETURNS_SELF` | API fluida; se verifica `operation(...)` y `success()` |
| `ModelToRepresentation`, `RepresentationToModel` | `mockStatic` | Mapeos fuera de la unidad |
| `Organizations.checkEnabled`, `OrganizationsValidation.validateUrl` | **Reales** (parte de la unidad) | Funciones puras cuyas entradas ya controlan los dobles |

**Evidencia de aislamiento:** los 60 tests Java pasaron, 60/60, en un contenedor **sin interfaz de red** (`network_mode: none`, solo `lo`; `kc-db` no resuelve) y con Maven *offline* (`results/java-tests-sin-red.log`).

### 6.4 UI (`DetailOrganization`)

| Dependencia | Doble | Suposición |
|---|---|---|
| Cliente admin | `findOne`/`updateById` como `vi.fn`, inyectados por **`AdminClientContext`** (el mismo contexto de la app) | `findOne` resuelve la org o `undefined`; `updateById` resuelve o rechaza |
| `useAlerts`, `useEnvironment` | Mock parcial de `@keycloak/keycloak-ui-shared`. El resto (`useFetch`, `FormSubmitButton`, `ErrorBoundary`) es real | — |
| Realm, permisos, server info | Proveedores de contexto con valores fijos por caso | `hasAccess` concede exactamente los permisos del caso |
| i18n | `t` devuelve la clave | Oráculo estable |
| Router | `MemoryRouter` real con la ruta real | — |
| Hijos pesados (`DomainsTab`, `MembersSection`, `GroupsSection`, `IdentityProviders`, `AdminEvents`) | Stubs con marcador | No son la unidad |

**No determinismo (Java y UI):** no hay reloj ni aleatoriedad. Cada test crea sus dobles; los mocks estáticos se cierran y los de vitest se limpian en cada test, así que el orden no importa.
En UI las esperas son `waitFor`/`findBy*`, nunca tiempos fijos.

---

## 7. Implementación y ejecución

### 7.1 Herramientas por tier

| Tier | Framework | Dónde viven los tests | Servicio Docker (imagen con tag fijo) |
|---|---|---|---|
| Datos | PL/pgSQL. `pg_temp.sq_case` verifica **SQLSTATE y nombre de restricción** | `delivery1/tests/sql/{_helpers,10-org,20-org-domain}.sql` | `sql-tests` (`postgres:17.6-alpine`) contra `kc-db` |
| Lógica y API | JUnit 6.1.3 (Jupiter), Mockito 5.21.0 | `keycloak/services/src/test/java/org/keycloak/organization/{validator,admin/resource}/` (mismo paquete que la clase) | `java-tests` (`maven:3.9.11-eclipse-temurin-21`) |
| UI | vitest 4.1.11, Testing Library, jsdom | `keycloak/js/apps/admin-ui/src/organizations/DetailOrganization.test.tsx` | `ui-tests` (`node:24.22.2-bookworm-slim` + pnpm 11.1.1) |

Cada test lleva su ID en el nombre (`@DisplayName` / `it(...)` / primer argumento de `sq_case`).
Hay copias entregables en `delivery1/tests/`.

### 7.2 El comando

```powershell
cd delivery1
docker compose up -d kc-db          # primera vez: docker compose run --rm kc-schema (ver README.md)
pwsh ./run-tests.ps1                # o: powershell -ExecutionPolicy Bypass -File .\run-tests.ps1   (-Tier datos|logica|api|ui)
```

- Ejecuta los cuatro tiers, cada uno en su servicio, e imprime `PASS|FAIL|ERROR <ID> <descripción>` por test.
- Los veredictos salen de los reportes reales: salida del oráculo SQL, XML de Surefire y JUnit de vitest.
- Códigos de salida: 0 todo PASS; 1 hay FAIL; 2 algún tier no produjo veredicto (por ejemplo, la BD apagada).
- Guarda los logs y reportes en `results/<fecha-hora>/` y copia la última corrida en `results/latest/`.
- Prerrequisitos, primer arranque y tiempos medidos: `delivery1/README.md`.

### 7.3 Evidencia de ejecución

Corrida de referencia, con el código de producción intacto.
Fuente: `results/20261130-201951/resumen.txt` (copia en `results/runner-final.txt`).

<!-- INICIO:RESUMEN-EJECUCION -->
```text
=== Tier datos : PASS  (42 PASS, 0 FAIL, 0 ERROR; exit del servicio = 0)
=== Tier logica : PASS  (25 PASS, 0 FAIL, 0 ERROR; exit del servicio = 0)
=== Tier api : PASS  (35 PASS, 0 FAIL, 0 ERROR; exit del servicio = 0)
=== Tier ui : PASS  (12 PASS, 0 FAIL, 0 ERROR; exit del servicio = 0)
=== RESUMEN GLOBAL: PASS - 114 veredictos: 114 PASS, 0 FAIL, 0 ERROR - tiers: datos=PASS, logica=PASS, api=PASS, ui=PASS - exit 0
```

Extracto de veredictos por test (la lista completa de 114 líneas está en el archivo fuente y en el anexo A):

```text
PASS DT-1.1 mismo realm y mismo nombre se rechaza por UK_ORG_NAME
PASS EX-2.8 borrar una org con 2 dominios se acepta y borra en cascada solo sus dominios (ON DELETE CASCADE)
PASS DT-3.7 gestionado, dominio de la org pero de OTRO IdP: exactamente 1 error de dominio
PASS DT-3.11 IDP_REVIEW, IdP vinculado y dominio no coincide (usuario aún no miembro): 1 error de dominio
PASS DT-4.2 delete() sin permiso de administrar: 403, no se elimina y no hay evento
PASS DT-5.2 get(orgId) inexistente y el llamador NO puede consultar: 403 (no revela si existe)
PASS DT-6.1 eventos de admin habilitados=true y permisos=["view-events"]: pestañas visibles ["settings","domains","attributes","members","groups","identityProviders","adminEvents"]
PASS EX-6.2 guardar falla: addError('organizationSaveError', error) y ninguna alerta de éxito
```
<!-- FIN:RESUMEN-EJECUCION -->

**Isolated, repeatable, self-checking:**
- El oráculo de cada caso es explícito: SQLSTATE y restricción; `assertEquals` sobre errores, status, mensaje y argumentos; `expect` sobre lo que ve el usuario.
- La suite SQL dio el mismo resultado en dos corridas seguidas, sin filas residuales.
- Los tests Java corren sin red.
- El runner distingue FAIL de ERROR. Con `kc-db` apagada da `datos=ERROR` y exit 2 (`results/runner-fallas-inyectadas.txt`, R-5).

### 7.4 "Romper a propósito": cada test puede fallar

Cada experimento aplica un cambio exacto (`delivery1/experiments/FX-n.env` + `parches/`), ejecuta el comando de §7.2 y **siempre** revierte (`trap EXIT`).
Después verifica que el archivo de producción es idéntico a HEAD o que el esquema da `schema-check` 25/25.

<!-- INICIO:EXPERIMENTOS -->
| ID | Componente | Cambio exacto | Deben fallar | Rojo observado (FAIL o ERROR) | Veredicto | Reversión verificada |
|---|---|---|---|---|---|---|
| <span style="white-space:nowrap">FX-1</span> | Tabla ORG | Se quita UK_ORG_NAME (REALM_ID, NAME) en la BD de prueba | DT-1.1 | DT-1.1 | CONFIRMADO | schema-check 25/25 |
| <span style="white-space:nowrap">FX-2</span> | Tabla ORG_DOMAIN | Se quita el NOT NULL de ORG_DOMAIN.ORG_ID (la FK sigue, pero una FK acepta NULL) | EX-2.3 | EX-2.3 | CONFIRMADO | schema-check 25/25 |
| <span style="white-space:nowrap">FX-3</span> | Tabla ORG (y su test DT-1.1) | FX-1 (sin UK_ORG_NAME) + se quita el ORACULO de DT-1.1: el INSERT duplicado se ejecuta y solo se imprime un SELECT, sin comparar (analogo a E1.2 del Lab 1) | (ninguno: el experimento espera VERDE) | ninguno | CONFIRMADO | schema-check 25/25, test restaurado |
| <span style="white-space:nowrap">FX-4</span> | OrganizationMemberValidator | Se invierte el resultado de la comparacion de dominio en validateEmailDomainMatch (linea 126) | DT-3.6 DT-3.7 DT-3.10 DT-3.11 | DT-3.10 DT-3.11 DT-3.12 DT-3.16 DT-3.6 DT-3.7 | CONFIRMADO | producción = HEAD |
| <span style="white-space:nowrap">FX-5</span> | OrganizationMemberValidator | Se cambia el mensaje 'Email not set' por 'Email is not set' (linea 90) | EP-3.1 BV-3.1 BV-3.2 EP-3.4 | BV-3.1 BV-3.2 EP-3.1 EP-3.4 | CONFIRMADO | producción = HEAD |
| <span style="white-space:nowrap">FX-6</span> | OrganizationResource | Se elimina auth.orgs().requireManage(organization) de delete() (linea 100) | DT-4.2 | DT-4.2 DT-4.3 | CONFIRMADO | producción = HEAD |
| <span style="white-space:nowrap">FX-7</span> | OrganizationsResource | Se intercambian 404 y 403 en get(orgId) cuando la org no existe (lineas 210-212) | DT-5.1 DT-5.2 | DT-5.1 DT-5.2 | CONFIRMADO | producción = HEAD |
| <span style="white-space:nowrap">FX-8</span> | DetailOrganization | Se quita el try/catch de save() (lineas 56-62) | EX-6.2 | EX-6.2 | CONFIRMADO | producción = HEAD |
| <span style="white-space:nowrap">FX-9</span> | Runner (causa raiz de la nota 2.0) | Con FX-4 aplicado se ejecuta el runner ANTIGUO (tests/run-all-tests.sh de la entrega original) y luego el nuevo | DT-3.6 DT-3.7 DT-3.10 DT-3.11 | DT-3.10 DT-3.11 DT-3.12 DT-3.16 DT-3.6 DT-3.7 · runner antiguo: Logic **PASS** | CONFIRMADO | producción = HEAD |
| <span style="white-space:nowrap">FX-10</span> | OrganizationMemberValidator | Se quita la guarda 'organization == null \|\|' (linea 67): con la org sin resolver ya no se omite la validacion | DT-3.1 | DT-3.1 | CONFIRMADO | producción = HEAD |
| <span style="white-space:nowrap">FX-11</span> | OrganizationMemberValidator | Todo miembro se trata como gestionado: 'else if (organization.isManaged(user))' -> 'else if (true)' (linea 108) | DT-3.4 | DT-3.4 | CONFIRMADO | producción = HEAD |
| <span style="white-space:nowrap">FX-12</span> | OrganizationMemberValidator | Se quita 'expectedDomains.isEmpty() \|\|' en las dos ramas (lineas 105 y 110): sin dominios esperados ahora hay error | DT-3.5 DT-3.13 DT-3.14 DT-3.8 DT-3.9 | DT-3.13 DT-3.14 DT-3.5 DT-3.8 DT-3.9 | CONFIRMADO | producción = HEAD |
| <span style="white-space:nowrap">FX-13</span> | AbstractSimpleValidator (clase base heredada por el validador; modulo server-spi) | Una lista de valores vacia ahora se valida como valor null (linea 48). Requiere reinstalar server-spi en ~/.m2 antes y despues | BV-3.3 | BV-3.3 | CONFIRMADO | producción = HEAD, server-spi reinstalado |
| <span style="white-space:nowrap">FX-14</span> | OrganizationResource | Tres cambios, uno por caso: (a) delete: 'if (removed)' -> 'if (true)' [DT-4.4]; (b) update deja de capturar ModelValidationException [EX-4.2]; (c) update responde 400 a rep null = la correccion de H-A1 [EX-4.3, que caracteriza la NPE] | DT-4.4 EX-4.2 EX-4.3 | DT-4.4 EX-4.2 EX-4.3 | CONFIRMADO | producción = HEAD |
| <span style="white-space:nowrap">FX-15</span> | OrganizationsResource | Dos cambios, uno por caso: (a) el duplicado responde 400 en vez de 409 [DT-5.6]; (b) create deja de capturar ModelValidationException [EX-5.4] | DT-5.6 EX-5.4 | DT-5.6 EX-5.4 | CONFIRMADO | producción = HEAD |

Salida completa de cada experimento: `results/experiments/FX-n.txt`. Definiciones: `delivery1/experiments/`.
<!-- FIN:EXPERIMENTOS -->

Además de FX-1…FX-15, cada uno de los 114 casos tiene al menos una falla inyectada que lo pone en rojo:
- mutantes de PIT con matriz completa: `results/pit-matriz/mutations.xml`, atributo `killingTests`;
- 30 mutantes del esquema y 15 mutantes sobre-restrictivos: `results/mutacion-esquema-despues.txt`, `results/experiments/mutacion-esquema-aceptados.txt`;
- 10 mutaciones de UI: `results/ui-fallas-inyectadas.txt`;
- los experimentos E-L/E-A/R anteriores.

El detalle por ID está en el **anexo A**.

---

## 8. Adecuación

Análisis completo: `evidence/adecuacion-REQ-07.md`.
Reportes: `results/jacoco-{antes,despues}/`, `results/pit-{antes,despues}/`, `results/cobertura-ui-{antes,despues}/`, `results/mutacion-esquema-{antes,despues}.txt`.
Herramientas: JaCoCo 0.8.16 y PIT 1.30.2 (perfil `sq-adecuacion` de `services/pom.xml`), cobertura v8 de vitest. Los mutadores de PIT son `DEFAULTS`.

### 8.1 Cobertura de ramas (antes → después del fortalecimiento)

| Componente | Ramas | Lo que queda sin ejecutar y por qué |
|---|---|---|
| `ORG`/`ORG_DOMAIN` | Medida propia: **cobertura de restricciones**, lado aceptado y rechazado de cada una: 50/52 → **52/52** | Faltaban el rechazo de la PK `(ID, NAME)` y de `ID` NOT NULL de `ORG_DOMAIN`; se agregaron EX-2.11 y EX-2.13. No existe una herramienta estándar de cobertura de ramas para DDL, y cada restricción es una "decisión" con dos lados |
| `OrganizationMemberValidator` | 36/36 → **36/36 (100 %)**; líneas 66/67 → **67/67** | Antes, `getId()` (l. 55) no se ejecutaba; se agregó EP-3.5 |
| `OrganizationResource` | Alcance 7/8 → **8/8**; clase 8/8 | Faltaba la rama `session == null` del constructor (l. 68), cubierta por EX-4.4. Quedan sin ejecutar los localizadores `members()`, `invitations()`, `identityProvider()` y `groups()` (l. 140–155): son subrecursos fuera de alcance |
| `OrganizationsResource` | Alcance 9/10 → **10/10**; clase 10/30 (33,3 %) | Faltaba la rama `session == null` (l. 83), cubierta por EX-5.5. Quedan sin ejecutar `search`, `resolveIdentityProvider`, `getOrganizationCount` y `getOrganizations` (l. 158–280, 20 ramas): endpoints fuera de alcance |
| `DetailOrganization` | **100 %** de ramas; sentencias 90,9 % → **93,9 %** | La l. 108 (guardado desde la cabecera) queda cubierta por ST-6.3/6.4. Siguen sin ejecutar el *reset* de la pestaña *Attributes* (l. 165, lo invoca `AttributesForm`, un hijo fuera de la unidad) y el cambio de sub-pestaña de *Events* (l. 206, contenido stub) |

### 8.2 Mutación (cuatro componentes)

| Componente | Herramienta | Puntaje antes | Puntaje después |
|---|---|---|---|
| `OrganizationMemberValidator` | PIT | 33/35 (94 %) | **34/35 (97 %)**; el sobreviviente es equivalente |
| `OrganizationResource` (alcance) | PIT | 11/12 (91 %) | **12/12 (100 %)** |
| `OrganizationsResource` (alcance) | PIT | 13/15 (86 %) | **15/15 (100 %)** |
| `ORG`/`ORG_DOMAIN` | Mutación del esquema (`scripts/mutacion-esquema.sh`) | 27/27 | **30/30**. El "antes" estaba sobreestimado: ningún mutante tocaba la PK de `ORG_DOMAIN` |

El total general de PIT (61/94, *test strength* 98 %) incluye 32 mutantes sin cobertura, todos en métodos fuera de alcance.

**Sobrevivientes y fortalecimiento** (líneas reales):

| Mutante (clase:línea, mutador) | Por qué sobrevivía | Test agregado | Después |
|---|---|---|---|
| `OrganizationMemberValidator:55`, retorno vacío en `getId` | Ningún test lo ejecutaba | EP-3.5 | Muerto por EP-3.5 |
| `OrganizationResource:68`, `session == null` → false | Nunca se construía sin sesión | EX-4.4 | Muerto por EX-4.4 |
| `OrganizationsResource:83`, ídem | Ídem | EX-5.5 | Muerto por EX-5.5 |
| `OrganizationsResource:105`, se quita `checkEnabled` en `create` | `create` no se probaba con la feature deshabilitada | EX-5.6 | Muerto por EX-5.6 |
| `OrganizationMemberValidator:136`, `brokers.isEmpty()` → false | **Equivalente.** Sin brokers, el filtro de dominios devuelve el mismo conjunto vacío que el `return` temprano. Solo cambia que se llama a `getDomains()`, y matarlo exige acoplar el test a la implementación | — | Sobrevive (equivalente) |

Fuente: `results/pit-despues/sobrevivientes-antes-y-quien-los-mata.md`.

---

## 9. Hallazgos

### 9.1 Defectos (esperado vs. observado)

| ID | Componente | Esperado | Observado | Evidencia |
|---|---|---|---|---|
| H-A1 | `OrganizationResource.update` | Un cuerpo nulo responde **400**, como `create` ("Organization cannot be null.") | `NullPointerException` (500), porque se lee `organizationRep.getName()` sin validar | EX-4.3 (caracterización) frente a EX-5.3. FX-14(c) aplica la corrección y EX-4.3 pasa a rojo, como se espera |
| H-L1 | `OrganizationMemberValidator` | Según `managing-domains.adoc`, *"a domain with no identity provider configured still participates in organization resolution and **email validation**"*, así que se espera que se acepte como dominio válido de la org | Para un miembro **gestionado**, un email en un dominio de la org sin IdP se **rechaza**: solo cuentan los dominios vinculados a su IdP home | DT-3.16 |
| H-U2 | `DetailOrganization` | Guardar valida el formulario (`handleSubmit`) | Habilitar/deshabilitar desde la cabecera guarda `form.getValues()` **sin validar**, e incluye ediciones pendientes de *Settings* | Código l. 108; ST-6.3 fija que se guarda `enabled=false` |

### 9.2 Problemas en la especificación

| ID | Problema | Evidencia |
|---|---|---|
| H-A0 | La precondición de autorización de `OrganizationResource.get()` solo está en un **comentario** (Javadoc). El método no verifica permisos y confía en `OrganizationsResource.get(orgId)`. La entrega anterior probó el 404/403 en el componente equivocado. Upstream documentó este contrato "parent-gated" en `aa5623e2` (2026-06-03) | DT-4.1 (0 interacciones con `auth.orgs()`), DT-5.1…5.4 |
| H-A2 | `create` puede responder **409** (duplicado), pero sus `@APIResponse` declaran solo 201/400/403 | DT-5.6 |
| H-D1 | `ORG.REALM_ID` y `ORG.GROUP_ID` no tienen FK: la BD acepta realms y grupos inexistentes y la integridad depende solo de la capa JPA | EX-1.8; mutante A-08 (agregar la FK) lo pone en rojo |
| H-D2 | El esquema no exige que `ORG_DOMAIN.REALM_ID` coincida con el realm de su org, aunque la unicidad del dominio depende de esa columna | EX-2.10; mutante A-12 (FK compuesta) lo pone en rojo |
| H-D3 | La PK de `ORG_DOMAIN` es compuesta `(ID, NAME)`: el mismo `ID` admite varios nombres. No aparecía en el contrato inicial del equipo | `results/schema-check.txt`; EX-2.11, EX-2.12 |
| H-E1 | El `jpa-changelog-26.8.0.xml` de la imagen 26.8.0 difiere del local en precondiciones (`onSqlOutput` TEST→IGNORE y *drops* de índices de sesiones). Corresponde al *fix* upstream `9da3ba79` ("addressing manual migration issues due to TEST"). El DDL de `ORG`/`ORG_DOMAIN` es idéntico. Riesgo, **no ejecutado** (las suites no arrancan un servidor): un servidor compilado desde la copia local sobre el mismo volumen encuentra checksums distintos en esos changesets | `results/changelog-diff-imagen-vs-local.txt`, `results/frecuencia-cambio-upstream.txt` |
| H-U1 | Si la org no existe, el usuario ve la clave cruda `notFound` en una alerta genérica con *reload*, sin vista dedicada ni enlace al listado | EX-6.1 |
| H-L2 | La verificación de formato (`emailValidator().validate(...).isValid()`) mira **todo** el contexto: si ya trae errores, se omite la validación de dominio. Hoy no ocurre porque el *user profile* crea un contexto por validador | Lectura de código (`AttributeValidatorMetadata:80`) |

### 9.3 Componentes difíciles de probar, y por qué

- **Estáticos y casts en el validador:** `Organizations.*`, `emailValidator()` y `Profile` son estáticos, y `doValidate` hace un cast a `UserProfileAttributeValidationContext`. Hizo falta `mockStatic` (Mockito *inline*) y el contexto real. La entrega anterior fallaba exactamente aquí: mockeaba la interfaz genérica, lo que daba `ClassCastException`.
- **Compilación pesada:** `keycloak-services` tiene 1630 fuentes. La primera compilación con sus módulos tarda 12 min 42 s. Una mutación de producción recompilaba todo (unos 5 min) hasta usar la recompilación solo de archivos modificados (`results/java-build-primera-compilacion.log`, `README.md`).
- **API sin servidor:** `Response`, `UriBuilder` y `ForbiddenException` necesitan una implementación JAX-RS (RESTEasy en scope test). El `argLine` del Surefire padre omite `@{argLine}`, así que JaCoCo requirió un perfil propio.
- **UI:** depende de seis contextos (cliente, realm, acceso, server info, ayuda y error) y de un build previo de `keycloak-admin-client` con Kiota (.NET), que necesitó `libssl`/`libicu` en la imagen. En PF5 el *switch* es un `checkbox`.
- **Datos:** la PK de `ORG` la referencian 4 FKs, así que mutarla exigió una copia de la BD. El `NOT NULL` de `ORG_DOMAIN.ID`/`NAME` lo implica la PK.
- **Proceso:** el runner antiguo simulaba tres tiers con `echo` y siempre salía verde. FX-9 lo reproduce: con FX-4 aplicado, el runner antiguo reporta **4/4 tiers PASS**. Eso incluye el tier SQL, que pasa aunque `psql` ni siquiera está instalado en el host, porque su runner solo buscaba la palabra "ERROR" en la salida. El runner nuevo, en cambio, marca 6 FAIL y exit 1 (`results/experiments/FX-9.txt`). Esa es la causa directa de que la falla inducida en la sustentación no se viera.

---

## Anexo A. Trazabilidad ID → test → veredicto → fallas que lo ponen en rojo

Generada por `delivery1/scripts/documento.py` a partir de:
- `scripts/casos.py`;
- los fuentes de los tests;
- `results/20261130-201951/resumen.txt`;
- `results/pit-matriz/mutations.xml`;
- `results/mutacion-esquema-despues.txt` y `results/experiments/*.txt`;
- `results/ui-fallas-inyectadas.txt`.

El script falla si hay un ID huérfano en cualquier dirección.

<!-- INICIO:TRAZABILIDAD -->
| ID | Test (archivo o clase#método) | Veredicto | Fallas inyectadas que lo ponen en rojo |
|---|---|---|---|
| <span style="white-space:nowrap">BV-1.1</span> | `tests/sql/10-org.sql` | PASS | A-02, A-03 |
| <span style="white-space:nowrap">BV-1.2</span> | `tests/sql/10-org.sql` | PASS | M-D06 |
| <span style="white-space:nowrap">BV-1.3</span> | `tests/sql/10-org.sql` | PASS | A-01, A-02, A-04 |
| <span style="white-space:nowrap">BV-1.4</span> | `tests/sql/10-org.sql` | PASS | M-D08 |
| <span style="white-space:nowrap">BV-1.5</span> | `tests/sql/10-org.sql` | PASS | A-05 |
| <span style="white-space:nowrap">BV-1.6</span> | `tests/sql/10-org.sql` | PASS | M-D07 |
| <span style="white-space:nowrap">DT-1.1</span> | `tests/sql/10-org.sql` | PASS | FX-1, M-D09 |
| <span style="white-space:nowrap">DT-1.2</span> | `tests/sql/10-org.sql` | PASS | A-06, A-07 |
| <span style="white-space:nowrap">DT-1.3</span> | `tests/sql/10-org.sql` | PASS | A-07, M-D10 |
| <span style="white-space:nowrap">DT-1.4</span> | `tests/sql/10-org.sql` | PASS | A-07 |
| <span style="white-space:nowrap">DT-1.5</span> | `tests/sql/10-org.sql` | PASS | M-D11 |
| <span style="white-space:nowrap">DT-1.6</span> | `tests/sql/10-org.sql` | PASS | A-07, M-D12 |
| <span style="white-space:nowrap">EP-1.1</span> | `tests/sql/10-org.sql` | PASS | A-01 |
| <span style="white-space:nowrap">EP-1.2</span> | `tests/sql/10-org.sql` | PASS | A-02 |
| <span style="white-space:nowrap">EX-1.1</span> | `tests/sql/10-org.sql` | PASS | M-D04 |
| <span style="white-space:nowrap">EX-1.2</span> | `tests/sql/10-org.sql` | PASS | M-D05 |
| <span style="white-space:nowrap">EX-1.3</span> | `tests/sql/10-org.sql` | PASS | M-D02 |
| <span style="white-space:nowrap">EX-1.4</span> | `tests/sql/10-org.sql` | PASS | M-D03 |
| <span style="white-space:nowrap">EX-1.5</span> | `tests/sql/10-org.sql` | PASS | A-14, M-D01 |
| <span style="white-space:nowrap">EX-1.6</span> | `tests/sql/10-org.sql` | PASS | M-D13, M-D14 |
| <span style="white-space:nowrap">EX-1.7</span> | `tests/sql/10-org.sql` | PASS | A-15 |
| <span style="white-space:nowrap">EX-1.8</span> | `tests/sql/10-org.sql` | PASS | A-08 |
| <span style="white-space:nowrap">BV-2.1</span> | `tests/sql/20-org-domain.sql` | PASS | A-10, M-D19 |
| <span style="white-space:nowrap">BV-2.2</span> | `tests/sql/20-org-domain.sql` | PASS | M-D21 |
| <span style="white-space:nowrap">DT-2.1</span> | `tests/sql/20-org-domain.sql` | PASS | M-D22 |
| <span style="white-space:nowrap">DT-2.2</span> | `tests/sql/20-org-domain.sql` | PASS | M-D22, M-D23 |
| <span style="white-space:nowrap">DT-2.3</span> | `tests/sql/20-org-domain.sql` | PASS | A-11 |
| <span style="white-space:nowrap">EP-2.1</span> | `tests/sql/20-org-domain.sql` | PASS | A-09 |
| <span style="white-space:nowrap">EP-2.2</span> | `tests/sql/20-org-domain.sql` | PASS | M-D19, M-D20 |
| <span style="white-space:nowrap">EX-2.1</span> | `tests/sql/20-org-domain.sql` | PASS | A-13 |
| <span style="white-space:nowrap">EX-2.2</span> | `tests/sql/20-org-domain.sql` | PASS | M-D15 |
| <span style="white-space:nowrap">EX-2.3</span> | `tests/sql/20-org-domain.sql` | PASS | FX-2, M-D16 |
| <span style="white-space:nowrap">EX-2.4</span> | `tests/sql/20-org-domain.sql` | PASS | M-D17 |
| <span style="white-space:nowrap">EX-2.5</span> | `tests/sql/20-org-domain.sql` | PASS | M-D18 |
| <span style="white-space:nowrap">EX-2.6</span> | `tests/sql/20-org-domain.sql` | PASS | M-D19, M-D24 |
| <span style="white-space:nowrap">EX-2.7</span> | `tests/sql/20-org-domain.sql` | PASS | A-09, M-D19, M-D26 |
| <span style="white-space:nowrap">EX-2.8</span> | `tests/sql/20-org-domain.sql` | PASS | M-D24, M-D25 |
| <span style="white-space:nowrap">EX-2.9</span> | `tests/sql/20-org-domain.sql` | PASS | M-D26, M-D27 |
| <span style="white-space:nowrap">EX-2.10</span> | `tests/sql/20-org-domain.sql` | PASS | A-12 |
| <span style="white-space:nowrap">EX-2.11</span> | `tests/sql/20-org-domain.sql` | PASS | A-13, M-D28, M-D30 |
| <span style="white-space:nowrap">EX-2.12</span> | `tests/sql/20-org-domain.sql` | PASS | M-D29 |
| <span style="white-space:nowrap">EX-2.13</span> | `tests/sql/20-org-domain.sql` | PASS | M-D30 |
| <span style="white-space:nowrap">BV-3.1</span> | `OrganizationMemberValidatorTest#emptyEmail` | PASS | FX-5, PIT Validator:67, PIT Validator:71, PIT Validator:76, PIT Validator:89, PIT Validator:90 |
| <span style="white-space:nowrap">BV-3.2</span> | `OrganizationMemberValidatorTest#whitespaceEmail` | PASS | FX-5, PIT Validator:67, PIT Validator:71, PIT Validator:76, PIT Validator:89, PIT Validator:90 |
| <span style="white-space:nowrap">BV-3.3</span> | `OrganizationMemberValidatorTest#emptyValueList` | PASS | FX-13 |
| <span style="white-space:nowrap">DT-3.1</span> | `OrganizationMemberValidatorTest#orgNotResolved` | PASS | FX-10 |
| <span style="white-space:nowrap">DT-3.2</span> | `OrganizationMemberValidatorTest#notMemberOutsideIdpReview` | PASS | PIT Validator:67 |
| <span style="white-space:nowrap">DT-3.3</span> | `OrganizationMemberValidatorTest#inputHintIsNotEmail` | PASS | PIT Validator:85 |
| <span style="white-space:nowrap">DT-3.4</span> | `OrganizationMemberValidatorTest#unmanagedMemberIsNotValidated` | PASS | FX-11 |
| <span style="white-space:nowrap">DT-3.5</span> | `OrganizationMemberValidatorTest#managedWithoutHomeBroker` | PASS | FX-12 |
| <span style="white-space:nowrap">DT-3.6</span> | `OrganizationMemberValidatorTest#managedDomainMatches` | PASS | FX-4, FX-9, PIT Validator:101, PIT Validator:110, PIT Validator:126, PIT Validator:127 |
| <span style="white-space:nowrap">DT-3.7</span> | `OrganizationMemberValidatorTest#managedDomainOfAnotherBroker` | PASS | FX-4, FX-9, PIT Validator:108, PIT Validator:110, PIT Validator:118, PIT Validator:130 (+5) |
| <span style="white-space:nowrap">DT-3.8</span> | `OrganizationMemberValidatorTest#idpReviewWithoutBrokerContext` | PASS | FX-12, PIT Validator:155 |
| <span style="white-space:nowrap">DT-3.9</span> | `OrganizationMemberValidatorTest#idpReviewBrokerNotLinked` | PASS | FX-12, PIT Validator:161, PIT Validator:165 |
| <span style="white-space:nowrap">DT-3.10</span> | `OrganizationMemberValidatorTest#idpReviewDomainMatches` | PASS | FX-4, FX-9, PIT Validator:101, PIT Validator:105, PIT Validator:126, PIT Validator:127 |
| <span style="white-space:nowrap">DT-3.11</span> | `OrganizationMemberValidatorTest#idpReviewDomainDoesNotMatch` | PASS | FX-4, FX-9, PIT Validator:103, PIT Validator:105, PIT Validator:118, PIT Validator:130 (+6) |
| <span style="white-space:nowrap">DT-3.12</span> | `OrganizationMemberValidatorTest#managedForeignDomain` | PASS | FX-4, FX-9, PIT Validator:108, PIT Validator:110, PIT Validator:118, PIT Validator:130 (+5) |
| <span style="white-space:nowrap">DT-3.13</span> | `OrganizationMemberValidatorTest#managedHomeBrokerWithoutDomains` | PASS | FX-12, PIT Validator:145 |
| <span style="white-space:nowrap">DT-3.14</span> | `OrganizationMemberValidatorTest#idpReviewLinkedBrokerWithoutDomains` | PASS | FX-12 |
| <span style="white-space:nowrap">DT-3.15</span> | `OrganizationMemberValidatorTest#nullUserForeignDomain` | PASS | PIT Validator:67, PIT Validator:71, PIT Validator:76 |
| <span style="white-space:nowrap">DT-3.16</span> | `OrganizationMemberValidatorTest#managedDomainWithoutRouting` | PASS | FX-4, FX-9, PIT Validator:108, PIT Validator:110, PIT Validator:118, PIT Validator:130 (+5) |
| <span style="white-space:nowrap">EP-3.1</span> | `OrganizationMemberValidatorTest#nullEmail` | PASS | FX-5, PIT Validator:67, PIT Validator:71, PIT Validator:76, PIT Validator:89, PIT Validator:90 |
| <span style="white-space:nowrap">EP-3.2</span> | `OrganizationMemberValidatorTest#notSupportedWhenFeatureDisabled` | PASS | PIT Validator:81 |
| <span style="white-space:nowrap">EP-3.3</span> | `OrganizationMemberValidatorTest#supportedWhenFeatureEnabled` | PASS | PIT Validator:81 |
| <span style="white-space:nowrap">EP-3.4</span> | `OrganizationMemberValidatorTest#nullUserBlankEmail` | PASS | FX-5, PIT Validator:67, PIT Validator:71, PIT Validator:76, PIT Validator:89, PIT Validator:90 |
| <span style="white-space:nowrap">EP-3.5</span> | `OrganizationMemberValidatorTest#idOfTheValidator` | PASS | PIT Validator:55 |
| <span style="white-space:nowrap">EX-3.1</span> | `OrganizationMemberValidatorTest#invalidFormatDelegatesToEmailValidator` | PASS | PIT Validator:67, PIT Validator:71, PIT Validator:76, PIT Validator:94 |
| <span style="white-space:nowrap">DT-4.1</span> | `OrganizationResourceTest#getReturnsFullRepresentationWithoutPermissionCheck` | PASS | PIT OrgRes:88 |
| <span style="white-space:nowrap">DT-4.2</span> | `OrganizationResourceTest#deleteWithoutManagePermission` | PASS | FX-6, PIT OrgRes:100 |
| <span style="white-space:nowrap">DT-4.3</span> | `OrganizationResourceTest#deleteSuccess` | PASS | FX-6, PIT OrgRes:100, PIT OrgRes:102, PIT OrgRes:103, PIT OrgRes:104 |
| <span style="white-space:nowrap">DT-4.4</span> | `OrganizationResourceTest#deleteNotRemoved` | PASS | FX-14 |
| <span style="white-space:nowrap">DT-4.5</span> | `OrganizationResourceTest#updateWithoutManagePermission` | PASS | PIT OrgRes:121 |
| <span style="white-space:nowrap">DT-4.6</span> | `OrganizationResourceTest#updateRenameToExistingName` | PASS | PIT OrgRes:123, PIT OrgRes:124 |
| <span style="white-space:nowrap">DT-4.7</span> | `OrganizationResourceTest#updateRenameToFreeName` | PASS | PIT OrgRes:123, PIT OrgRes:131, PIT OrgRes:132 |
| <span style="white-space:nowrap">DT-4.8</span> | `OrganizationResourceTest#updateKeepingName` | PASS | PIT OrgRes:131, PIT OrgRes:132 |
| <span style="white-space:nowrap">EX-4.1</span> | `OrganizationResourceTest#updateWithInvalidRedirectUrl` | PASS | PIT OrgRes:129 |
| <span style="white-space:nowrap">EX-4.2</span> | `OrganizationResourceTest#updateModelValidationError` | PASS | FX-14 |
| <span style="white-space:nowrap">EX-4.3</span> | `OrganizationResourceTest#updateWithNullRepresentation` | PASS | FX-14 |
| <span style="white-space:nowrap">EX-4.4</span> | `OrganizationResourceTest#builtWithoutSession` | PASS | PIT OrgRes:68, PIT OrgRes:88 |
| <span style="white-space:nowrap">BV-5.1</span> | `OrganizationsResourceTest#getWithBlankId[1]` | PASS | PIT OrgsRes:203 |
| <span style="white-space:nowrap">BV-5.2</span> | `OrganizationsResourceTest#getWithBlankId[2]` | PASS | PIT OrgsRes:203 |
| <span style="white-space:nowrap">BV-5.3</span> | `OrganizationsResourceTest#getWithBlankId[3]` | PASS | PIT OrgsRes:203 |
| <span style="white-space:nowrap">BV-5.4</span> | `OrganizationsResourceTest#createWithAcceptedRedirectUrl[1]` | PASS | PIT OrgsRes:118 |
| <span style="white-space:nowrap">BV-5.5</span> | `OrganizationsResourceTest#createWithAcceptedRedirectUrl[2]` | PASS | PIT OrgsRes:118 |
| <span style="white-space:nowrap">BV-5.6</span> | `OrganizationsResourceTest#createWithAcceptedRedirectUrl[3]` | PASS | PIT OrgsRes:118 |
| <span style="white-space:nowrap">BV-5.7</span> | `OrganizationsResourceTest#createWithAcceptedRedirectUrl[4]` | PASS | PIT OrgsRes:118 |
| <span style="white-space:nowrap">BV-5.8</span> | `OrganizationsResourceTest#createWithRejectedRedirectUrl[1]` | PASS | PIT OrgsRes:112 |
| <span style="white-space:nowrap">BV-5.9</span> | `OrganizationsResourceTest#createWithRejectedRedirectUrl[2]` | PASS | PIT OrgsRes:112 |
| <span style="white-space:nowrap">BV-5.10</span> | `OrganizationsResourceTest#createWithRejectedRedirectUrl[3]` | PASS | PIT OrgsRes:112 |
| <span style="white-space:nowrap">DT-5.1</span> | `OrganizationsResourceTest#getMissingWithQueryPermission` | PASS | FX-7, PIT OrgsRes:209, PIT OrgsRes:210 |
| <span style="white-space:nowrap">DT-5.2</span> | `OrganizationsResourceTest#getMissingWithoutQueryPermission` | PASS | FX-7, PIT OrgsRes:209 |
| <span style="white-space:nowrap">DT-5.3</span> | `OrganizationsResourceTest#getExistingWithoutViewPermission` | PASS | PIT OrgsRes:215 |
| <span style="white-space:nowrap">DT-5.4</span> | `OrganizationsResourceTest#getExistingWithViewPermission` | PASS | PIT OrgRes:88, PIT OrgsRes:215, PIT OrgsRes:216, PIT OrgsRes:218 |
| <span style="white-space:nowrap">DT-5.5</span> | `OrganizationsResourceTest#createWithoutManagePermission` | PASS | PIT OrgsRes:104 |
| <span style="white-space:nowrap">DT-5.6</span> | `OrganizationsResourceTest#createDuplicate` | PASS | FX-15 |
| <span style="white-space:nowrap">DT-5.7</span> | `OrganizationsResourceTest#createSuccess` | PASS | PIT OrgsRes:116, PIT OrgsRes:117, PIT OrgsRes:118 |
| <span style="white-space:nowrap">EX-5.1</span> | `OrganizationsResourceTest#getWhenFeatureDisabledAndCanQuery` | PASS | PIT OrgsRes:201 |
| <span style="white-space:nowrap">EX-5.2</span> | `OrganizationsResourceTest#getWhenFeatureDisabledAndCannotQuery` | PASS | PIT OrgsRes:201 |
| <span style="white-space:nowrap">EX-5.3</span> | `OrganizationsResourceTest#createWithNullRepresentation` | PASS | PIT OrgsRes:107 |
| <span style="white-space:nowrap">EX-5.4</span> | `OrganizationsResourceTest#createModelValidationError` | PASS | FX-15 |
| <span style="white-space:nowrap">EX-5.5</span> | `OrganizationsResourceTest#builtWithoutSession` | PASS | PIT OrgsRes:201, PIT OrgsRes:83 |
| <span style="white-space:nowrap">EX-5.6</span> | `OrganizationsResourceTest#createWhenFeatureDisabled` | PASS | PIT OrgsRes:105 |
| <span style="white-space:nowrap">DT-6.1</span> | `DetailOrganization.test.tsx` | PASS | E-U6 |
| <span style="white-space:nowrap">DT-6.2</span> | `DetailOrganization.test.tsx` | PASS | E-U5 |
| <span style="white-space:nowrap">DT-6.3</span> | `DetailOrganization.test.tsx` | PASS | E-U5 |
| <span style="white-space:nowrap">DT-6.4</span> | `DetailOrganization.test.tsx` | PASS | E-U5 |
| <span style="white-space:nowrap">EP-6.1</span> | `DetailOrganization.test.tsx` | PASS | E-U2 |
| <span style="white-space:nowrap">EP-6.2</span> | `DetailOrganization.test.tsx` | PASS | E-U8 |
| <span style="white-space:nowrap">EX-6.1</span> | `DetailOrganization.test.tsx` | PASS | E-U7 |
| <span style="white-space:nowrap">EX-6.2</span> | `DetailOrganization.test.tsx` | PASS | FX-8, E-U1 |
| <span style="white-space:nowrap">ST-6.1</span> | `DetailOrganization.test.tsx` | PASS | E-U10, E-U9 |
| <span style="white-space:nowrap">ST-6.2</span> | `DetailOrganization.test.tsx` | PASS | E-U10 |
| <span style="white-space:nowrap">ST-6.3</span> | `DetailOrganization.test.tsx` | PASS | E-U3, E-U4 |
| <span style="white-space:nowrap">ST-6.4</span> | `DetailOrganization.test.tsx` | PASS | E-U4 |

**Control:** 114 IDs en el catálogo = 114 tests en el código = 114 veredictos en la referencia; 0 huérfanos; 114/114 casos con al menos una falla inyectada que los puso en rojo. Leyenda: `FX-n` experimento de §7.4; `PIT Clase:línea` mutante de PIT (matriz completa; Validator = OrganizationMemberValidator, OrgRes = OrganizationResource, OrgsRes = OrganizationsResource); `M-Dnn` mutante del esquema; `A-nn` mutante sobre-restrictivo del esquema; `E-Un` mutación de la UI.
<!-- FIN:TRAZABILIDAD -->
