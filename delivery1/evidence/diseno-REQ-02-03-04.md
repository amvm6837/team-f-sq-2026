# Diseño, contratos y aislamiento: datos, lógica y API (REQ-02, REQ-03, REQ-04)

Este archivo es el insumo de las secciones 4 (contratos), 5 (diseño de pruebas), 6 (aislamiento) y 9 (hallazgos) del documento entregable (REQ-09).
Todos los veredictos provienen de corridas guardadas en `../results/`.
Convención de fuentes de cada pre/postcondición:
- **[Changelog]**: Liquibase.
- **[Catálogo]**: PostgreSQL migrado.
- **[Doc]**: documentación oficial de Keycloak en `keycloak/docs/documentation/server_admin/topics/organizations/`.
- **[OpenAPI]**: anotaciones `@APIResponse`.
- **[Comentario]**: Javadoc o comentario del código.
- **[Código]**.
- **[Suposición]**: se dedujo solo del código y no hay documentación que lo respalde.

---

## 1. Tier de datos: tablas `ORG` y `ORG_DOMAIN` (REQ-02)

**Ejecución:** `docker compose run --rm sql-tests`.
Fuentes: `tests/sql/_helpers.sql`, `10-org.sql` y `20-org-domain.sql`.
**Resultado:** 39/39 PASS en REQ-02 (`results/sql-tests.txt`), igual en dos corridas seguidas y con 0 filas residuales. Tras REQ-07 son **42/42** (`results/latest/resumen.txt`).

### 1.1 Contrato

| Regla | Fuente |
|---|---|
| `ORG`: PK `(ID)`; NOT NULL en `ENABLED`, `REALM_ID`, `GROUP_ID`, `NAME`, `ALIAS` | [Changelog] 25.0.0-org y 26.0.0-org-alias; [Catálogo] |
| `NAME` y `ALIAS` son VARCHAR(255), `DESCRIPTION` VARCHAR(4000) y `REDIRECT_URL` VARCHAR(2048) | [Changelog] 25.0.0-org, 26.0.0-33201-org-redirect-url |
| Únicos `UK_ORG_NAME (REALM_ID, NAME)`, `UK_ORG_ALIAS (REALM_ID, ALIAS)` y `UK_ORG_GROUP (GROUP_ID)` | [Changelog] y [Catálogo] |
| `ORG.REALM_ID` y `ORG.GROUP_ID` **no** tienen FK | [Catálogo] (`pg_constraint`) |
| `ORG_DOMAIN`: PK **compuesta** `(ID, NAME)`; NOT NULL en `ID`, `NAME`, `VERIFIED`, `ORG_ID`, `REALM_ID`, `AUTO_REDIRECT`; `AUTO_REDIRECT` tiene default `false` | [Changelog] 25.0.0-org y 26.8.0-org-domain-*; [Catálogo] |
| Único `UK_ORG_DOMAIN_REALM_NAME (REALM_ID, NAME)` | [Changelog] 26.8.0-org-domain-realm-id-not-null |
| `FK_ORG_DOMAIN_ORG`: `ORG_ID → ORG.ID`, **ON DELETE CASCADE** | [Changelog] 26.8.0-org-domain-add-org-fk; [Catálogo] |
| `FK_ORG_DOMAIN_IDP`: `IDP_ID → IDENTITY_PROVIDER.INTERNAL_ID`, **ON DELETE SET NULL** | [Changelog] 26.8.0-org-domain-add-idp-fk; [Catálogo] |

### 1.2 Infraestructura de aserción y aislamiento

`_helpers.sql` cumple el papel de `assert_equals`/`try_insert` del Lab 1, con un oráculo más fuerte.
- `pg_temp.sq_case(id, desc, estímulo, SQLSTATE esperado [, restricción esperada] [, consulta de verificación, valor esperado])` ejecuta el estímulo y captura `RETURNED_SQLSTATE` y `CONSTRAINT_NAME`.
  Si se pide, evalúa además una consulta posterior.
  Un rechazo por un motivo distinto del esperado (otro SQLSTATE, u otra restricción con el mismo SQLSTATE) da **FAIL**.
- Cada caso imprime `PASS <ID> …` o `FAIL <ID> …: esperado X, obtenido Y`.
  Un FAIL no detiene la suite.
  Los contadores se llevan en secuencias temporales, porque `nextval` no es transaccional y sobrevive al rollback.
  `sq_summary` imprime el resumen y, si hubo al menos un FAIL, lanza un error: `psql` sale con código ≠ 0 y el runner marca `SUITE FAIL`.
- **Aislamiento.** Cada suite corre en una transacción que termina en `ROLLBACK`, y cada caso va entre `SAVEPOINT caso` y `ROLLBACK TO SAVEPOINT caso`.
  Los fixtures (orgs `sqt-*` e IdP `sqt-idp-1`) se crean dentro del caso.
  Antes de empezar, la suite exige 0 filas `sqt-%` y al terminar lo vuelve a comprobar.
  Gracias a que `ORG` no tiene FK, no hace falta crear realms ni grupos.

### 1.3 Casos

| ID | Componente | Condición | Técnica | Esperado |
|---|---|---|---|---|
| EP-1.1 | ORG | Fila completa válida | EP válida | Aceptada; los valores se guardan tal cual |
| EP-1.2 | ORG | Sin `DESCRIPTION` ni `REDIRECT_URL` | EP válida | Aceptada; ambas columnas NULL |
| EX-1.1…1.5 | ORG | `NAME`, `ALIAS`, `REALM_ID`, `GROUP_ID` o `ENABLED` en NULL | EP inválida | `23502` |
| BV-1.1/1.2 | ORG | `NAME` de 255 o 256 caracteres | BVA | Aceptada (longitud 255) / `22001` |
| BV-1.3/1.4 | ORG | `REDIRECT_URL` de 2048 o 2049 caracteres | BVA | Aceptada / `22001` |
| BV-1.5/1.6 | ORG | `DESCRIPTION` de 4000 o 4001 caracteres | BVA | Aceptada / `22001` |
| DT-1.1…1.4 | ORG | (mismo realm, mismo nombre): (sí,sí), (sí,no), (no,sí), (no,no) | Tabla de decisión | Solo (sí,sí) da `23505 uk_org_name` |
| DT-1.5/1.6 | ORG | Mismo alias en el mismo realm / en otro realm | Tabla de decisión | `23505 uk_org_alias` / aceptada |
| EX-1.6 | ORG | Dos orgs con el mismo `GROUP_ID`, aunque estén en otro realm | Excepcional | `23505 uk_org_group` |
| EX-1.7 | ORG | `ID` repetido | Excepcional | `23505 ORG_pkey` |
| EX-1.8 | ORG | `REALM_ID` y `GROUP_ID` inexistentes | Caracterización | Aceptada (no hay FK) **[Hallazgo H-D1]** |
| EP-2.1 | ORG_DOMAIN | Fila completa con IdP vinculado | EP válida | Aceptada tal cual |
| EP-2.2 | ORG_DOMAIN | Sin `AUTO_REDIRECT` ni `IDP_ID` | EP válida | `AUTO_REDIRECT = false`; `IDP_ID` NULL |
| BV-2.1/2.2 | ORG_DOMAIN | `NAME` de 255 o 256 caracteres | BVA | Aceptada / `22001` |
| EX-2.1…2.4 | ORG_DOMAIN | `NAME`, `VERIFIED`, `ORG_ID` o `REALM_ID` en NULL | EP inválida | `23502` |
| EX-2.5 | ORG_DOMAIN | `AUTO_REDIRECT` NULL explícito | Excepcional | `23502` (el default solo aplica si la columna se omite) |
| EX-2.6 | ORG_DOMAIN | `ORG_ID` inexistente | Excepcional | `23503 fk_org_domain_org` |
| EX-2.7 | ORG_DOMAIN | `IDP_ID` inexistente | Excepcional | `23503 fk_org_domain_idp` |
| DT-2.1…2.3 | ORG_DOMAIN | Mismo dominio: misma org y realm / otra org del mismo realm / otro realm | Tabla de decisión | `23505 uk_org_domain_realm_name` / `23505` / aceptada |
| EX-2.8 | ORG / ORG_DOMAIN | `DELETE` de una org que tiene 2 dominios | Excepcional | Aceptado; borra en cascada **solo** sus dominios |
| EX-2.9 | ORG_DOMAIN | `DELETE` del IdP vinculado | Excepcional | Aceptado; el dominio queda con `IDP_ID` NULL |
| EX-2.10 | ORG_DOMAIN | `REALM_ID` del dominio distinto del de su org | Caracterización | Aceptada (no hay restricción de coherencia) **[Hallazgo H-D2]** |
| EX-2.11 | ORG_DOMAIN | Mismo `ID` y `NAME`, en otro realm | Excepcional (REQ-07) | `23505 ORG_DOMAIN_pkey` |
| EX-2.12 | ORG_DOMAIN | Mismo `ID` con otro `NAME` | Caracterización (REQ-07) | Aceptada (la PK es compuesta) |
| EX-2.13 | ORG_DOMAIN | `ID` NULL | EP inválida (REQ-07) | `23502` |

Cambios de numeración respecto de la propuesta de REQ-02:
- EX-2.5 pasó a ser "AUTO_REDIRECT NULL explícito".
- "Org inexistente" pasó a EX-2.6, "IdP inexistente" a EX-2.7 y "borrar org con dominios" a EX-2.8.
- Se agregaron BV-2.x, EX-1.7, EX-1.8, EX-2.9 y EX-2.10.
- Los ST-1.x y ST-2.x originales se eliminaron del tier de datos, como indica REQ-02.

---

## 2. Lógica: `OrganizationMemberValidator` (REQ-03)

**Ejecución:** `docker compose run --rm java-tests test OrganizationMemberValidatorTest`.
**Resultado:** 24/24 PASS en REQ-03 (`results/java-tests.log` y `results/surefire/`). Tras REQ-07 son **25/25** (`results/latest/resumen.txt`).

### 2.1 Contrato

**Estímulo:** `validate(valor, inputHint, UserProfileAttributeValidationContext, config)`, el punto de entrada público de `AbstractSimpleValidator`.
Así lo invoca `AttributeValidatorMetadata`, con los valores del atributo en forma de lista.

| # | Pre/postcondición | Fuente |
|---|---|---|
| C1 | El contexto **debe** ser `UserProfileAttributeValidationContext`, porque el código hace un cast | [Código] |
| C2 | Sin org resuelta → no valida | [Código] **[Suposición]** |
| C3 | Hay usuario, el contexto no es `IDP_REVIEW` y el usuario no es miembro → no valida | [Comentario] línea 66 |
| C4 | `inputHint ≠ "email"` → no valida | [Código] **[Suposición]** |
| C5 | Email en blanco (null, vacío o solo espacios) → **1** error `organization-member-validator`/`email`/`Email not set` | [Código] **[Suposición]** |
| C6 | Formato inválido → este validador no agrega error propio; delega en el validador de email | [Código] **[Suposición]** |
| C7 | Miembro no gestionado → no se valida el dominio | [Comentario] línea 114 |
| C8 | Gestionado → dominios esperados = los de la org vinculados a sus IdP "home". Sin IdP home o sin dominios → sin error | [Doc] `managing-domains.adoc` ("When no domain is assigned, members are not validated against domain restrictions"); el resto, [Código] |
| C9 | `IDP_REVIEW` → dominios esperados = los vinculados al IdP del flujo de broker. Sin contexto de broker, IdP no vinculado o sin dominios → sin error | [Comentario] líneas 151 y 166; [Código] |
| C10 | El dominio no coincide → **1** error con el mensaje `Email domain does not match any domain from the organization` | [Doc] `managing-domains.adoc` ("enforce that users are not allowed to use a domain in their emails other than those associated with an organization… federated from identity providers"); mensaje: [Código] |
| C11 | `user == null` (registro) → org resuelta por sesión; email en blanco → error C5; dominio: `isManaged(null)` es falso → no se valida | [Código] **[Suposición]**: que `isManaged(null)` devuelva `false` lo garantiza el doble, no está verificado en la implementación real |
| C12 | Lista de valores vacía → `AbstractSimpleValidator` no llama a `doValidate` → 0 errores | [Código] |
| C13 | `isSupported` ⇔ la feature `ORGANIZATION` está habilitada | [Código] |

### 2.2 Dobles (aislamiento)

| Dependencia | Doble | Suposición que hace el doble |
|---|---|---|
| `UserProfileAttributeValidationContext` | **Objeto real** | Ninguna: su única lógica es acumular errores en un `LinkedHashSet`. El oráculo lee ese conjunto real |
| `AttributeContext` | mock | Entrega la sesión, el usuario y el `UserProfileContext` configurados |
| `KeycloakSession` | mock | `getAttribute(BrokeredIdentityContext.class.getName())` devuelve el contexto de broker o null |
| `OrganizationModel` | mock | `isMember`, `isManaged`, `getDomains` y `getIdentityProviders` son coherentes entre sí y cada llamada devuelve un `Stream` nuevo |
| `BrokeredIdentityContext` | mock | `getIdpConfig()` devuelve el IdP del flujo |
| `Organizations.resolveOrganization / resolveHomeBroker / getMatchingDomain` | `mockStatic`, que se cierra en `@AfterEach` | `getMatchingDomain(d, org)` devuelve el dominio de la org cuyo nombre es `d`, o null |
| `BuiltinValidators.emailValidator()` | `mockStatic` que devuelve un `EmailValidator` falso | Con un email inválido, agrega su propio error (id `email`) al contexto |
| `Profile.isFeatureEnabled` | `mockStatic` (solo en EP-3.2/3.3) | — |
| Modelos de valor (`OrganizationDomainModel`, `IdentityProviderModel`) | Objetos reales | — |

No determinismo: no hay reloj ni aleatoriedad.
Cada test crea sus dobles y cierra los mocks estáticos, así que el orden de ejecución no importa.
**Arranque distinto por caso:** los casos de omisión (DT-3.1/3.2/3.3) parten del arranque de DT-3.7, que **sí** produce un error, y cambian una sola condición.
Si el validador dejara de omitir, el test fallaría.

### 2.3 Casos

| ID | Condición | Esperado |
|---|---|---|
| DT-3.1 | Org no resuelta | 0 errores; el validador de email no se invoca |
| DT-3.2 | No miembro, contexto UPDATE_PROFILE | 0 errores |
| DT-3.3 | `inputHint = firstName` | 0 errores |
| EP-3.1 / BV-3.1 / BV-3.2 | Email `null`, `""` o `"   "` | Exactamente 1 error `Email not set` |
| BV-3.3 | `List.of()` | 0 errores (C12) |
| EX-3.1 | Formato inválido | 1 error total con id `email`; 0 errores de `organization-member-validator` |
| DT-3.4 | Miembro no gestionado, dominio ajeno | 0 errores; no se consulta `resolveHomeBroker` |
| DT-3.5 | Gestionado sin IdP home | 0 errores |
| DT-3.6 | Gestionado, dominio del IdP home | 0 errores |
| DT-3.7 | Gestionado, dominio de la org pero de **otro** IdP | 1 error de dominio |
| DT-3.12 | Gestionado, dominio ajeno a la org | 1 error de dominio |
| DT-3.13 | Gestionado, IdP home sin dominios | 0 errores |
| DT-3.16 | Gestionado, dominio de la org **sin IdP** | 1 error de dominio **[Hallazgo H-L1]** |
| DT-3.8 | IDP_REVIEW sin contexto de broker | 0 errores |
| DT-3.9 | IDP_REVIEW, IdP no vinculado | 0 errores |
| DT-3.10 | IDP_REVIEW, vinculado, coincide | 0 errores |
| DT-3.11 | IDP_REVIEW, vinculado, no coincide, usuario aún **no** miembro | 1 error de dominio |
| DT-3.14 | IDP_REVIEW, vinculado, sin dominios para ese IdP | 0 errores |
| DT-3.15 | `user == null`, dominio ajeno | 0 errores (C11) |
| EP-3.4 | `user == null`, email en blanco | 1 error `Email not set` |
| EP-3.2 / EP-3.3 | Feature deshabilitada / habilitada | `isSupported` false / true |
| EP-3.5 | `getId()` (REQ-07) | `"organization-member-validator"` = `ID` (el mismo id que llevan sus errores) |

Se conservaron los IDs DT-3.1…3.11 de REQ-03.
Los casos nuevos van de DT-3.12 a DT-3.16, y se agregaron BV-3.3 y EP-3.4.

---

## 3. API: `OrganizationsResource` y `OrganizationResource` (REQ-04)

**Ejecución:** `docker compose run --rm java-tests test 'OrganizationsResourceTest,OrganizationResourceTest'`.
**Resultado:** 32/32 PASS en REQ-04 (21 + 11). Tras REQ-07 son **35/35** (`results/latest/resumen.txt`).

### 3.1 Corrección de diseño respecto de la entrega anterior

`OrganizationResource.get()` **no** verifica permisos ni devuelve 404.
Su Javadoc lo declara como precondición: *"caller must have passed through `OrganizationsResource#get(String)` which enforces `requireView`"*.
Los 404/403 viven en `OrganizationsResource.get(orgId)`.
Por eso DT-4.2/4.3 de la entrega original estaban asignados al componente equivocado; es el hallazgo de especificación H-A0.
Ahora DT-4.1 verifica justamente que `get()` **no** consulta permisos.

### 3.2 Contrato

| Operación | Pre/postcondición | Fuente |
|---|---|---|
| `OrganizationsResource.get(orgId)` | Feature deshabilitada: 404 "Organizations not enabled for this realm." si el llamador puede consultar; si no, 403 | [Código] `Organizations.checkEnabled` |
| | `orgId` en blanco → 400 "Id cannot be null." | [Código] |
| | No existe: 404 "Organization not found." si puede consultar; si no, 403 (no revela existencia) | [Código] |
| | Existe sin permiso de ver → 403 (`requireView`), y no se fija en el contexto | [Código] |
| | Existe con permiso → fija la org en `KeycloakContext` y devuelve su `OrganizationResource` | [Código] |
| `create(rep)` | Sin permiso de administrar → 403 | [OpenAPI] 403; [Código] |
| | `rep == null` → 400 "Organization cannot be null." | [OpenAPI] 400; [Código] |
| | URL de redirección inválida → 400 "Organization redirect URL is not valid." | [OpenAPI] 400; [Código] |
| | `ModelDuplicateException` → **409** con el mensaje | [Código] (**no** está en las `@APIResponse` de `create`) **[Hallazgo H-A2]** |
| | `ModelValidationException` → 400 con el mensaje | [Código] |
| | Éxito → 201, `Location = <colección>/<id>`, `rep.id = id`, evento `CREATE` + `success()` | [OpenAPI] 201; [Código] |
| `OrganizationResource.get()` | Devuelve `toRepresentation(org, false)`. **[Precondición]** ya pasó por `OrganizationsResource.get` | [Comentario] |
| `delete()` | Sin permiso → 403. `remove` = true → 204 y evento `DELETE`. `remove` = false → 400 "organization couldn't be deleted" | [OpenAPI] 204/400/403; [Código] |
| `update(rep)` | Sin permiso → 403. Renombrar a un nombre que existe (búsqueda exacta) → 409. Mismo nombre → no se consulta duplicado. URL inválida o `ModelValidationException` → 400. Éxito → 204 y evento `UPDATE` | [OpenAPI] 204/400/403/409; [Código] |
| | `rep == null` → `NullPointerException` (no 400) | [Código] **[Hallazgo H-A1]** |
| Todos | En los caminos de error **no** se emite evento de administración | [Código] **[Suposición]**: no está documentado |

### 3.3 Dobles (aislamiento)

| Dependencia | Doble | Suposición |
|---|---|---|
| `KeycloakSession` | mock | Entrega el `OrganizationProvider` y el `KeycloakContext` |
| `OrganizationProvider` | mock | `isEnabled()` = true salvo en EX-5.1/5.2; `create`, `getById`, `remove` y `getAllStream` se configuran por caso |
| `AdminPermissionEvaluator.orgs()` | mock explícito | Los `require*` son `void` y señalan la falta de permiso lanzando `ForbiddenException`; por defecto conceden |
| `AdminEventBuilder` | mock con `RETURNS_SELF` | API fluida; se verifica `operation(...)` y `success()` |
| `KeycloakContext`, `KeycloakUriInfo` | mock | Ruta absoluta de la colección = `http://localhost:8080/admin/realms/acme-realm/organizations` |
| `ModelToRepresentation`, `RepresentationToModel` | `mockStatic`, que se cierra en `@AfterEach` | Mapeos fuera de la unidad |
| `Organizations.checkEnabled` | **Real (parte de la unidad)** | Función pura de `provider.isEnabled()` y `auth.orgs().canQuery()`, que ya son dobles |
| `OrganizationsValidation.validateUrl` | **Real (parte de la unidad)** | Función pura del mismo dominio que usa `UriValidator` sin sesión. Sus límites entran como BVA (BV-5.4…5.10) |
| `ErrorResponse`, `UriBuilder`, `Response` | Reales | RESTEasy está en scope test; no se usa red |

No se arranca Keycloak, JPA ni red: los tests corren en el JVM de Surefire.

### 3.4 Casos

| ID | Endpoint | Condición | Esperado |
|---|---|---|---|
| EX-5.1 / EX-5.2 | `get(orgId)` | Feature deshabilitada; puede o no puede consultar | 404 "Organizations not enabled for this realm." / 403; no se busca la org |
| BV-5.1…5.3 | `get(orgId)` | `orgId` null, `""` o `"   "` | 400 "Id cannot be null."; no se busca |
| DT-5.1 / DT-5.2 | `get(orgId)` | No existe; puede o no puede consultar | 404 "Organization not found." / 403; no se fija contexto |
| DT-5.3 | `get(orgId)` | Existe, sin permiso de ver | 403; no se fija contexto |
| DT-5.4 | `get(orgId)` | Existe, con permiso | `setOrganization(org)` y el recurso devuelve la representación de **esa** org |
| DT-5.5 | `create` | Sin permiso de administrar | 403; no se crea nada; sin evento |
| EX-5.3 | `create` | `rep == null` | 400 "Organization cannot be null." |
| DT-5.6 | `create` | Duplicado | 409 con el mensaje; sin evento |
| EX-5.4 | `create` | `ModelValidationException` | 400 con el mensaje; sin evento |
| DT-5.7 | `create` | Válido | 201; `Location …/org-1`; `rep.id = org-1`; `toModel` 1 vez; evento CREATE |
| BV-5.4…5.7 | `create` | `redirectUrl` null, `""`, `http://…`, `https://…` | 201 |
| BV-5.8…5.10 | `create` | `ftp://…`, relativa, con espacio | 400 "Organization redirect URL is not valid."; sin evento |
| DT-4.1 | `get()` | — | Representación completa; **0** interacciones con `auth.orgs()` |
| DT-4.2 | `delete()` | Sin permiso | 403; no `remove`; sin evento |
| DT-4.3 | `delete()` | `remove` = true | 204; `remove` 1 vez; evento DELETE |
| DT-4.4 | `delete()` | `remove` = false | 400 "organization couldn't be deleted"; sin evento |
| DT-4.5 | `update` | Sin permiso | 403; no consulta duplicado; no modifica; sin evento |
| DT-4.6 | `update` | Renombra a un nombre existente | 409 "A organization with the same name already exists."; no modifica |
| DT-4.7 | `update` | Renombra a un nombre libre | Busca `getAllStream(nombre, true, -1, -1)`; 204; evento UPDATE |
| DT-4.8 | `update` | Mismo nombre | No consulta duplicado; 204; evento UPDATE |
| EX-4.1 | `update` | URL inválida | 400; no modifica; sin evento |
| EX-4.2 | `update` | `ModelValidationException` | 400 con el mensaje; sin evento |
| EX-4.3 | `update` | `rep == null` | `NullPointerException` **[Hallazgo H-A1]** |
| EX-4.4 | constructor + `get()` | Construido sin sesión (REQ-07) | `get()` devuelve la representación; caracteriza el guard `session == null` |
| EX-5.5 | constructor + `get(orgId)` | Construido sin sesión, sin proveedor (REQ-07) | 404 "Organizations not enabled for this realm." |
| EX-5.6 | `create` | Organizaciones deshabilitadas (REQ-07) | 404 "Organizations not enabled for this realm."; no se crea; sin evento |

---

## 4. Hallazgos (para REQ-09 §9)

| ID | Hallazgo | Evidencia |
|---|---|---|
| H-D1 | `ORG.REALM_ID` y `ORG.GROUP_ID` no tienen FK: la BD acepta una org en un realm o grupo inexistente. La integridad la mantiene solo la capa JPA | EX-1.8; [Catálogo] |
| H-D2 | El esquema no exige que `ORG_DOMAIN.REALM_ID` coincida con el realm de su org. `UK_ORG_DOMAIN_REALM_NAME` depende de una columna que nada amarra a la org | EX-2.10 |
| H-D3 | La PK de `ORG_DOMAIN` es compuesta `(ID, NAME)`, no `(ID)`. No aparecía en el contrato original | `results/schema-check.txt` |
| H-L1 | Posible discrepancia entre doc y código. `managing-domains.adoc` dice que "a domain with no identity provider configured still participates in organization resolution and **email validation**". Pero para un miembro **gestionado** solo cuentan los dominios vinculados a su IdP home, así que un email en un dominio de la org sin IdP se **rechaza** | DT-3.16 |
| H-L2 | `emailValidator().validate(...).isValid()` evalúa **todo** el contexto, no solo el email. Si el contexto ya trae errores, la validación de dominio se omite. En el user profile no ocurre porque `AttributeValidatorMetadata` crea un contexto nuevo por validador | Lectura de código (`AttributeValidatorMetadata:80`); no requiere test |
| H-A0 | La entrega anterior asignó el 404/403 a `OrganizationResource.get()`, pero viven en `OrganizationsResource.get(orgId)` | DT-4.1, DT-5.1…5.4 |
| H-A1 | `update(null)` lanza `NullPointerException` (500 en HTTP) en lugar de 400. `create(null)` sí responde 400 | EX-4.3 vs EX-5.3 |
| H-A2 | `create` puede responder **409** (duplicado), pero sus `@APIResponse` solo declaran 201/400/403. La especificación OpenAPI está incompleta | DT-5.6 |
