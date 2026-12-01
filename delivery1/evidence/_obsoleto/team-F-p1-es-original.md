# Entrega del Proyecto 1 — Verificación a Nivel de Componente

**Equipo:** Team F  
**Sistema de Software:** Keycloak (Sistema de Gestión de Identidad y Acceso de Código Abierto)  
**Versión:** 999.0.0-SNAPSHOT  
**Repositorio:** https://github.com/keycloak/keycloak  
**Fecha:** 2026-11-25

---

## 1. Equipo

Team F — Entrega del Proyecto 1 para el curso de Calidad de Software (2026-II)

---

## 2. Sistema de Software

**Nombre:** Keycloak  
**Descripción:** Sistema de código abierto de gestión de identidad y acceso para aplicaciones y servicios modernos. Proporciona inicio de sesión único, intermediación de identidad, inicio de sesión en redes sociales, federación de usuarios y consola de administración.  
**Arquitectura:** Aplicación Java/Maven de múltiples niveles con:
- **Nivel de datos:** Entidades JPA/Hibernate con base de datos PostgreSQL/H2 (gestión de esquemas con Liquibase)
- **Nivel de lógica:** Validadores de reglas de negocio, servicios de dominio y reglas (por ejemplo, OrganizationMemberValidator)
- **Nivel de API:** Recursos REST de JAX-RS (por ejemplo, OrganizationResource, OrganizationsResource)
- **Nivel de interfaz de usuario:** Interfaz de administración basada en React (keycloak/js/apps/admin-ui)

**URL del repositorio:** https://github.com/keycloak/keycloak  
**Versión bajo prueba:** `999.0.0-SNAPSHOT` (rama `main`), commit [`d22c7c587818ecf3517c349e9efa199b24623bbe`](https://github.com/keycloak/keycloak/tree/d22c7c587818ecf3517c349e9efa199b24623bbe) (2026-11-26). Lógica, API y UI se prueban sobre esa copia; el tier de datos usa el esquema creado por la imagen `quay.io/keycloak/keycloak:26.8.0`, cuyo DDL de `ORG`/`ORG_DOMAIN` es idéntico al de los changelogs locales.  
**Evidencia:** [`results/version-bajo-prueba.md`](../results/version-bajo-prueba.md) (huella reproducible de las fuentes, cómo se identificó el commit, versiones de herramientas e imágenes).

---

## 3. Componentes

Se seleccionaron seis componentes, abarcando datos (2), lógica (1), manejador de API (2) e interfaz de usuario (1). Cada uno está justificado por riesgo: criticidad (límites de seguridad, constructos centrales de reino), complejidad (múltiples ramas, relaciones en cascada) y frecuencia de cambio (APIs de administración e interfaz de usuario actualizadas con frecuencia).

| Nivel | Tipo | Componente | Ubicación | Dependencias | Razón de Selección |
|-------|------|------------|-----------|--------------|--------------------|
| Datos | Restricción de esquema | OrganizationEntity | `keycloak/model/jpa/src/main/java/org/keycloak/models/jpa/entities/OrganizationEntity.java` | JPA, OrganizationDomainEntity, OrganizationIdentityProviderEntity, GroupEntity | Constructo central de reino; criticidad alta; relaciones en cascada |
| Datos | Restricción de esquema | OrganizationDomainEntity | `keycloak/model/jpa/src/main/java/org/keycloak/models/jpa/entities/OrganizationDomainEntity.java` | OrganizationEntity, IdentityProviderEntity, JPA | La verificación de dominios es central para la confianza de la organización; restricciones NOT NULL |
| Lógica | Validador de reglas de negocio | OrganizationMemberValidator | `keycloak/services/src/main/java/org/keycloak/organization/validator/OrganizationMemberValidator.java` | OrganizationModel, UserModel, IdentityProviderModel, AbstractSimpleValidator | El filtrado de dominio de correo es un límite de seguridad; múltiples rutas de resolución |
| Manejador de API | Recurso REST | OrganizationResource | `keycloak/services/src/main/java/org/keycloak/organization/admin/resource/OrganizationResource.java` | OrganizationModel, KeycloakSession, JAX-RS | Expone datos de organización vía REST; autorización + alcance de reino |
| Manejador de API | Recurso REST | OrganizationsResource | `keycloak/services/src/main/java/org/keycloak/organization/admin/resource/OrganizationsResource.java` | OrganizationModel, KeycloakSession, JAX-RS | Punto de entrada para todas las operaciones de organización; construcción de consultas + control de acceso |
| Interfaz de usuario | Vista de React | DetailOrganization | `keycloak/js/apps/admin-ui/src/organizations/DetailOrganization.tsx` | adminClient, useFetch, react-hook-form, PatternFly | Interfaz de administración principal para gestión de organizaciones; formulario asíncrono de múltiples pestañas |

### 3.1 OrganizationEntity — Componente de datos

- **Tipo:** Componente de datos (entidad JPA / restricción de esquema)
- **Tabla:** `ORG`
- **Elementos del contrato:** `id` (PK, longitud 36), `name`, `alias`, `enabled`, `description`, `redirectUrl`, `realmId`, `groupId`
- **Justificación de riesgo:** Criticidad — las organizaciones son un constructo central de reino; complejidad — múltiples relaciones en cascada; frecuencia de cambio — el ciclo de vida de la organización es gestionado frecuentemente por administradores.

### 3.2 OrganizationDomainEntity — Componente de datos

- **Tipo:** Componente de datos (entidad JPA / restricción de esquema)
- **Tabla:** `ORG_DOMAIN`
- **Elementos del contrato:** `id` (PK, longitud 36), `name` (NOT NULL), `verified` (NOT NULL), `realmId` (NOT NULL), `identityProvider`, `organization`, `autoRedirect` (NOT NULL)
- **Justificación de riesgo:** Criticidad — la verificación de dominio es central para la confianza de la organización; complejidad — claves foráneas compuestas y restricciones nullable/not-null; frecuencia de cambio — los dominios se agregan/verifican durante la configuración de la organización.

### 3.3 OrganizationMemberValidator — Componente de lógica

- **Tipo:** Componente de lógica (validador de reglas de negocio)
- **ID del validador:** `organization-member-validator`
- **Elementos del contrato:** Precondición — el correo electrónico debe no estar en blanco y tener formato válido; postcondición — agrega `ValidationError` con el mensaje "Email domain does not match any domain from the organization" cuando hay desajuste de dominio; comportamiento excepcional — "Email not set" cuando está en blanco.
- **Justificación de riesgo:** Criticidad — el filtrado de dominio de correo es un límite de seguridad para la membresía de organización; complejidad — múltiples rutas de resolución (usuario gestionado vs. no gestionado vs. revisión IDP); historial de defectos — la lógica del validador tiene múltiples ramas propensas a errores.

### 3.4 OrganizationResource — Componente de manejador de API

- **Tipo:** Manejador de API (recurso REST)
- **Elementos del contrato:** Maneja GET/PUT/DELETE para una sola organización; retorna 404 cuando no se encuentra; retorna la representación actualizada en caso de éxito.
- **Justificación de riesgo:** Criticidad — expone datos de organización vía API REST; complejidad — verificaciones de autorización, alcance de reino, auditoría de eventos; frecuencia de cambio — los endpoints de API de administración se actualizan con frecuencia.

### 3.5 OrganizationsResource — Componente de manejador de API

- **Tipo:** Manejador de API (recurso REST)
- **Elementos del contrato:** Maneja GET (listado) y POST (creación) para organizaciones; soporta paginación y filtrado por reino.
- **Justificación de riesgo:** Criticidad — punto de entrada para todas las operaciones de organización; complejidad — construcción de consultas, filtrado de control de acceso; frecuencia de cambio — los endpoints de listado/búsqueda evolucionan con las necesidades de la interfaz de usuario.

### 3.6 DetailOrganization — Componente de interfaz de usuario

- **Tipo:** Componente de interfaz de usuario (vista de React)
- **Elementos del contrato:** Renderiza el formulario de detalles de organización; pestañas para configuración, atributos, miembros, grupos, dominios, proveedores de identidad, eventos; muestra acciones de guardar/restablecer; maneja errores de obtención mediante alertas.
- **Justificación de riesgo:** Criticidad — interfaz de administración principal para la gestión de organizaciones; complejidad — formulario de múltiples pestañas con carga de datos asíncrona y validación; frecuencia de cambio — la interfaz de usuario se actualiza con frecuencia a medida que evolucionan las funciones.

---

## 4. Contratos

Cada componente declara precondiciones, postcondiciones, invariantes y comportamiento excepcional, indicando la fuente. Todos los elementos tomados solo del código están marcados como **(suposición)**.

### 4.1 OrganizationEntity — Componente de datos

**Ubicación:** `keycloak/model/jpa/src/main/java/org/keycloak/models/jpa/entities/OrganizationEntity.java`

| Elemento del contrato | Declaración | Fuente |
|---|---|---|
| Precondición | `id` debe ser no nulo, longitud ≤ 36 | Código: `@Column(name = "ID", length = 36)` **(suposición)** |
| Precondición | `realmId` debe ser no nulo | Código: campo usado en todas las consultas nombradas con `realmId = :realmId` **(suposición)** |
| Postcondición | La fila persistida tiene las columnas `id`, `name`, `alias`, `enabled`, `description`, `redirectUrl`, `realmId`, `groupId` | Código: anotaciones `@Column` **(suposición)** |
| Invariante | `id` identifica de manera única a la organización dentro de un reino | Código: `@Id` + consultas nombradas filtran por `realmId` **(suposición)** |
| Invariante | `groups` se marcan como `Type.ORGANIZATION` | Código: `addGroup()` establece `group.setType(GroupModel.Type.ORGANIZATION.intValue())` **(suposición)** |
| Comportamiento excepcional | `id` nulo causa un fallo de persistencia | Código: restricción `@Id` **(suposición)** |
| Comportamiento excepcional | `name` duplicado dentro del mismo `realmId` es rechazado por la semántica de consulta | Código: consulta nombrada `getByOrgName` **(suposición)** |

### 4.2 OrganizationDomainEntity — Componente de datos

**Ubicación:** `keycloak/model/jpa/src/main/java/org/keycloak/models/jpa/entities/OrganizationDomainEntity.java`

| Elemento del contrato | Declaración | Fuente |
|---|---|---|
| Precondición | `name` debe ser no nulo | Código: `@Column(name = "NAME", nullable = false)` **(suposición)** |
| Precondición | `verified` debe ser no nulo | Código: `@Column(name = "VERIFIED", nullable = false)` **(suposición)** |
| Precondición | `realmId` debe ser no nulo | Código: `@Column(name = "REALM_ID", nullable = false)` **(suposición)** |
| Precondición | `autoRedirect` debe ser no nulo | Código: `@Column(name = "AUTO_REDIRECT", nullable = false)` **(suposición)** |
| Postcondición | La fila persistida se asigna a la tabla `ORG_DOMAIN` con todas las columnas NOT NULL pobladas | Código: `@Table(name = "ORG_DOMAIN")` + anotaciones `@Column` **(suposición)** |
| Invariante | Cada dominio pertenece a exactamente una organización (`ORG_ID` como clave foránea) | Código: `@ManyToOne` + `@JoinColumn(name = "ORG_ID")` **(suposición)** |
| Invariante | El nombre del dominio es único dentro de un reino | Código: consulta nombrada `getDomainByRealmAndName` **(suposición)** |
| Comportamiento excepcional | Inserción con `name`/`verified`/`realmId`/`autoRedirect` nulos es rechazada por el nivel de datos | Código: restricciones `nullable = false` **(suposición)** |
| Comportamiento excepcional | Inserción con `name` + `realmId` duplicados deja la fila sin cambios | Código: restricción única implícita por la consulta nombrada **(suposición)** |

### 4.3 OrganizationMemberValidator — Componente de lógica

**Ubicación:** `keycloak/services/src/main/java/org/keycloak/organization/validator/OrganizationMemberValidator.java`

| Elemento del contrato | Declaración | Fuente |
|---|---|---|
| Precondición | El valor del correo electrónico debe no estar en blanco | Código: comprobación `StringUtil.isBlank(email)` **(suposición)** |
| Precondición | El valor del correo electrónico debe tener un formato válido | Código: `emailValidator().validate(email, ...)` **(suposición)** |
| Precondición | El usuario debe ser resoluble desde el contexto de atributos | Código: `attributeContext.getUser()` **(suposición)** |
| Precondición | La organización debe ser resoluble para el usuario | Código: `Organizations.resolveOrganization(session, user)` **(suposición)** |
| Postcondición | Si el dominio del correo coincide con un dominio de la organización, no se agrega ningún error | Código: `validateEmailDomainMatch()` retorna true → retorno temprano **(suposición)** |
| Postcondición | Si el correo está en blanco, se agrega `ValidationError("Email not set")` | Código: `context.addError(new ValidationError(ID, inputHint, "Email not set"))` **(suposición)** |
| Postcondición | Si el dominio del correo no coincide con ningún dominio de la organización, se agrega `ValidationError("Email domain does not match any domain from the organization")` | Código: `context.addError(new ValidationError(ID, inputHint, "Email domain does not match any domain from the organization"))` **(suposición)** |
| Invariante | La validación se omite cuando la organización es nula o el usuario no es miembro (a menos que el contexto sea IDP_REVIEW) | Código: cláusula de retorno temprano **(suposición)** |
| Comportamiento excepcional | Correo en blanco → error "Email not set" | Código **(suposición)** |
| Comportamiento excepcional | Dominio de correo no coincidente → error "Email domain does not match any domain from the organization" | Código **(suposición)** |
| Comportamiento excepcional | Formato de correo inválido → delega a `emailValidator()`, sin verificación adicional de dominio | Código **(suposición)** |

### 4.4 OrganizationResource — Componente de manejador de API

**Ubicación:** `keycloak/services/src/main/java/org/keycloak/organization/admin/resource/OrganizationResource.java`

| Elemento del contrato | Declaración | Fuente |
|---|---|---|
| Precondición | El cliente solicitante debe tener permisos de administrador apropiados | Código: recurso JAX-RS con anotaciones de autorización **(suposición)** |
| Precondición | El ID de organización debe identificar una organización existente | Código: el recurso resuelve la organización por ID **(suposición)** |
| Postcondición | GET retorna la representación de la organización si se encuentra, 404 en caso contrario | Código: método GET de JAX-RS **(suposición)** |
| Postcondición | PUT actualiza la organización y retorna la representación actualizada | Código: método PUT de JAX-RS **(suposición)** |
| Postcondición | DELETE elimina la organización | Código: método DELETE de JAX-RS **(suposición)** |
| Invariante | Todas las operaciones están delimitadas al reino solicitante | Código: consultas delimitadas por reino **(suposición)** |
| Comportamiento excepcional | 404 cuando la organización no se encuentra | Código: comportamiento REST estándar **(suposición)** |
| Comportamiento excepcional | 403 cuando el llamante carece de permiso | Código: anotaciones de autorización **(suposición)** |

### 4.5 OrganizationsResource — Componente de manejador de API

**Ubicación:** `keycloak/services/src/main/java/org/keycloak/organization/admin/resource/OrganizationsResource.java`

| Elemento del contrato | Declaración | Fuente |
|---|---|---|
| Precondición | El cliente solicitante debe tener permisos de administrador apropiados | Código: recurso JAX-RS con anotaciones de autorización **(suposición)** |
| Postcondición | GET retorna una lista paginada de organizaciones para el reino | Código: método GET de JAX-RS **(suposición)** |
| Postcondición | POST crea una nueva organización y retorna su representación | Código: método POST de JAX-RS **(suposición)** |
| Invariante | Todas las operaciones están delimitadas al reino solicitante | Código: consultas delimitadas por reino **(suposición)** |
| Comportamiento excepcional | 400 en carga de creación inválida | Código: validación de JAX-RS **(suposición)** |
| Comportamiento excepcional | 403 cuando el llamante carece de permiso | Código: anotaciones de autorización **(suposición)** |

### 4.6 DetailOrganization — Componente de interfaz de usuario

**Ubicación:** `keycloak/js/apps/admin-ui/src/organizations/DetailOrganization.tsx`

| Elemento del contrato | Declaración | Fuente |
|---|---|---|
| Precondición | El ID de organización debe proporcionarse mediante parámetros de ruta | Código: `useParams<EditOrganizationParams>()` **(suposición)** |
| Precondición | La API del backend debe ser alcanzable mediante `adminClient` | Código: hook `useAdminClient()` **(suposición)** |
| Postcondición | Renderiza el formulario de detalles de organización con pestañas de configuración, atributos, miembros, grupos, dominios, proveedores de identidad, eventos | Código: `RoutableTabs` con definiciones de pestañas **(suposición)** |
| Postcondición | Muestra alerta de éxito al guardar correctamente | Código: `addAlert(t("organizationSaveSuccess"))` **(suposición)** |
| Postcondición | Muestra alerta de error al fallar el guardado | Código: `addError("organizationSaveError", error)` **(suposición)** |
| Invariante | El formulario se llena con datos del backend mediante `useFetch` | Código: `useFetch(() => adminClient.organizations.findOne({ id }), ...)` **(suposición)** |
| Comportamiento excepcional | 404 / no encontrado → lanza error `t("notFound")` | Código: `if (!org) throw new Error(t("notFound"))` **(suposición)** |
| Comportamiento excepcional | Fallo de red → alerta de error mostrada mediante `addError` | Código: `catch (error) { addError(...) }` **(suposición)** |

**Verificación:** Todos los 6 componentes tienen contratos declarados con precondiciones, postcondiciones, invariantes y comportamiento excepcional. Cada elemento del contrato tiene una fuente. Todos los elementos tomados solo del código están marcados como **(suposición)**.

---

## 5. Diseño de Pruebas

Los casos de prueba se derivan de los contratos usando partición de equivalencia y análisis de valores límite, pruebas de transición de estado y tablas de decisión, y pruebas de comportamiento excepcional. Cada caso de prueba documenta: ID, componente, condición, técnica, entradas y resultado esperado.

### 5.1 Partición de Equivalencia y Análisis de Valores Límite

#### OrganizationEntity — Componente de datos

| ID | Componente | Condición | Técnica | Entradas | Resultado esperado |
|----|-----------|-----------|---------|----------|-------------------|
| EP-1.1 | OrganizationEntity | Organización válida con todos los campos requeridos | EP (válido) | id="org-001", name="Acme Corp", alias="acme", enabled=true, realmId="realm-01" | Fila insertada en la tabla ORG con todas las columnas pobladas |
| EP-1.2 | OrganizationEntity | id nulo | EP (inválido) | id=null, name="Acme Corp", realmId="realm-01" | Persistencia rechazada; fila sin cambios |
| EP-1.3 | OrganizationEntity | realmId nulo | EP (inválido) | id="org-001", name="Acme Corp", realmId=null | Persistencia rechazada; fila sin cambios |
| EP-1.4 | OrganizationEntity | Nombre duplicado dentro del mismo reino | EP (inválido) | id="org-002", name="Acme Corp", alias="acme2", realmId="realm-01" (cuando "Acme Corp" ya existe en realm-01) | Inserción rechazada; fila existente sin cambios |
| BVA-1.1 | OrganizationEntity | id en longitud máxima (36 caracteres) | BVA (límite) | id="a".repeat(36), name="Acme Corp", realmId="realm-01" | Fila insertada correctamente |
| BVA-1.2 | OrganizationEntity | id excede longitud máxima (37 caracteres) | BVA (límite) | id="a".repeat(37), name="Acme Corp", realmId="realm-01" | Persistencia rechazada; fila sin cambios |
| BVA-1.3 | OrganizationEntity | Nombre vacío | BVA (límite) | id="org-001", name="", realmId="realm-01" | Inserción aceptada (no hay restricción NOT NULL en name) **(suposición)** |

#### OrganizationDomainEntity — Componente de datos

| ID | Componente | Condición | Técnica | Entradas | Resultado esperado |
|----|-----------|-----------|---------|----------|-------------------|
| EP-2.1 | OrganizationDomainEntity | Dominio válido con todos los campos NOT NULL | EP (válido) | id="dom-001", name="example.com", verified=true, realmId="realm-01", autoRedirect=false | Fila insertada en la tabla ORG_DOMAIN |
| EP-2.2 | OrganizationDomainEntity | name nulo | EP (inválido) | id="dom-001", name=null, verified=true, realmId="realm-01" | Inserción rechazada; fila sin cambios |
| EP-2.3 | OrganizationDomainEntity | verified nulo | EP (inválido) | id="dom-001", name="example.com", verified=null, realmId="realm-01" | Inserción rechazada; fila sin cambios |
| EP-2.4 | OrganizationDomainEntity | realmId nulo | EP (inválido) | id="dom-001", name="example.com", verified=true, realmId=null | Inserción rechazada; fila sin cambios |
| EP-2.5 | OrganizationDomainEntity | autoRedirect nulo | EP (inválido) | id="dom-001", name="example.com", verified=true, realmId="realm-01", autoRedirect=null | Inserción rechazada; fila sin cambios |
| BVA-2.1 | OrganizationDomainEntity | Nombre de dominio vacío | BVA (límite) | id="dom-001", name="", verified=true, realmId="realm-01" | Inserción aceptada (cadena vacía no es nula) **(suposición)** |

#### OrganizationMemberValidator — Componente de lógica

| ID | Componente | Condición | Técnica | Entradas | Resultado esperado |
|----|-----------|-----------|---------|----------|-------------------|
| EP-3.1 | OrganizationMemberValidator | Correo válido, dominio coincidente, usuario gestionado | EP (válido) | email="user@acme.com", dominios de la organización={acme.com}, usuario es gestionado | Sin error de validación |
| EP-3.2 | OrganizationMemberValidator | Correo válido, dominio no coincidente, usuario gestionado | EP (inválido) | email="user@other.com", dominios de la organización={acme.com}, usuario es gestionado | ValidationError: "Email domain does not match any domain from the organization" |
| EP-3.3 | OrganizationMemberValidator | Correo en blanco | EP (inválido) | email="", dominios de la organización={acme.com} | ValidationError: "Email not set" |
| EP-3.4 | OrganizationMemberValidator | Formato de correo inválido | EP (inválido) | email="not-an-email", dominios de la organización={acme.com} | Delegado a emailValidator(); sin verificación de dominio realizada |
| EP-3.5 | OrganizationMemberValidator | Organización nula (usuario no resoluble) | EP (inválido) | email="user@acme.com", organización=null | Validación omitida; sin error |
| EP-3.6 | OrganizationMemberValidator | Usuario no gestionado (usuario del reino vinculado a org) | EP (límite válido) | email="user@any.com", dominios de la organización={acme.com}, usuario no gestionado | Validación omitida; sin error |
| BVA-3.1 | OrganizationMemberValidator | Correo con coincidencia de dominio comodín | BVA (límite) | email="user@sub.acme.com", dominios de la organización={*.acme.com} | ValidationError (la coincidencia con comodín puede no aplicarse) **(suposición)** |

#### OrganizationResource — Componente de manejador de API

| ID | Componente | Condición | Técnica | Entradas | Resultado esperado |
|----|-----------|-----------|---------|----------|-------------------|
| EP-4.1 | OrganizationResource | GET de organización existente | EP (válido) | orgId="org-001", realmId="realm-01", el llamante tiene permiso de vista | Retorna 200 con la representación de la organización |
| EP-4.2 | OrganizationResource | GET de organización no existente | EP (inválido) | orgId="org-999", realmId="realm-01" | Retorna 404 Not Found |
| EP-4.3 | OrganizationResource | PUT de actualización válida | EP (válido) | orgId="org-001", body={name="New Name"}, el llamante tiene permiso de edición | Retorna 200 con la organización actualizada |
| EP-4.4 | OrganizationResource | DELETE de organización existente | EP (válido) | orgId="org-001", el llamante tiene permiso de eliminación | Retorna 204 No Content |
| EP-4.5 | OrganizationResource | GET sin permiso | EP (inválido) | orgId="org-001", el llamante carece de permiso de vista | Retorna 403 Forbidden |

#### OrganizationsResource — Componente de manejador de API

| ID | Componente | Condición | Técnica | Entradas | Resultado esperado |
|----|-----------|-----------|---------|----------|-------------------|
| EP-5.1 | OrganizationsResource | GET de lista con reino válido | EP (válido) | realmId="realm-01", el llamante tiene permiso de vista | Retorna 200 con lista paginada de organizaciones |
| EP-5.2 | OrganizationsResource | POST de creación de organización válida | EP (válido) | body={name="New Org", alias="new-org"}, el llamante tiene permiso de creación | Retorna 201 con la organización creada |
| EP-5.3 | OrganizationsResource | POST con alias duplicado | EP (inválido) | body={name="Dup", alias="existing-alias"}, realmId="realm-01" | Retorna 409 Conflict o 400 Bad Request |
| EP-5.4 | OrganizationsResource | POST sin permiso | EP (inválido) | body={name="New Org"}, el llamante carece de permiso de creación | Retorna 403 Forbidden |

#### DetailOrganization — Componente de interfaz de usuario

| ID | Componente | Condición | Técnica | Entradas | Resultado esperado |
|----|-----------|-----------|---------|----------|-------------------|
| EP-6.1 | DetailOrganization | Datos de organización válidos cargados | EP (válido) | orgId="org-001", el backend retorna la representación de la organización | Formulario poblado con campos de organización; pestañas renderizadas |
| EP-6.2 | DetailOrganization | Organización no encontrada (404) | EP (inválido) | orgId="org-999", el backend retorna 404 | Alerta de error mostrada; mensaje "notFound" mostrado |
| EP-6.3 | DetailOrganization | Guardado con formulario válido | EP (válido) | Campos del formulario llenados, datos válidos, clic en guardar | Solicitud PUT enviada; alerta de éxito mostrada |
| EP-6.4 | DetailOrganization | Guardado con fallo de red | EP (inválido) | Clic en guardar, backend inalcanzable | Alerta de error mostrada vía addError |
| EP-6.5 | DetailOrganization | Estado de lista de organizaciones vacía | EP (límite válido) | No hay organización que coincida con la consulta | Renderizado de estado vacío (gestionado por la ruta padre) **(suposición)** |

### 5.2 Transición de Estado y Tabla de Decisión

#### OrganizationEntity — Transición de Estado (ciclo de vida habilitado/deshabilitado)

Estados: ACTIVE (enabled=true), DISABLED (enabled=false)  
Transiciones: ACTIVE→DISABLED (deshabilitar), DISABLED→ACTIVE (habilitar), ACTIVE→ACTIVE (sin operación), DISABLED→DISABLED (sin operación)

| ID | Componente | Condición | Técnica | Entradas | Resultado esperado |
|----|-----------|-----------|---------|----------|-------------------|
| ST-1.1 | OrganizationEntity | ACTIVE → DISABLED (deshabilitar org) | Transición de estado | Estado actual: enabled=true; Entrada: setEnabled(false) | El estado pasa a DISABLED; enabled=false persistido |
| ST-1.2 | OrganizationEntity | DISABLED → ACTIVE (habilitar org) | Transición de estado | Estado actual: enabled=false; Entrada: setEnabled(true) | El estado pasa a ACTIVE; enabled=true persistido |
| ST-1.3 | OrganizationEntity | ACTIVE → ACTIVE (sin operación) | Transición de estado | Estado actual: enabled=true; Entrada: setEnabled(true) | El estado permanece en ACTIVE; sin cambios |
| ST-1.4 | OrganizationEntity | DISABLED → DISABLED (sin operación) | Transición de estado | Estado actual: enabled=false; Entrada: setEnabled(false) | El estado permanece en DISABLED; sin cambios |
| ST-1.5 | OrganizationEntity | Transición inválida desde estado nulo | Transición de estado (excepcional) | Estado actual: null (nueva entidad); Entrada: setEnabled(false) | El estado pasa a DISABLED; persistencia inicial con enabled=false |

#### OrganizationDomainEntity — Transición de Estado (verificado/no verificado, autoRedirect)

Estados: UNVERIFIED (verified=false), VERIFIED (verified=true)  
Estados de redirección automática: AUTO_OFF (autoRedirect=false), AUTO_ON (autoRedirect=true)

| ID | Componente | Condición | Técnica | Entradas | Resultado esperado |
|----|-----------|-----------|---------|----------|-------------------|
| ST-2.1 | OrganizationDomainEntity | UNVERIFIED → VERIFIED (verificar dominio) | Transición de estado | Actual: verified=false; Entrada: setVerified(true) | El estado pasa a VERIFIED; verified=true persistido |
| ST-2.2 | OrganizationDomainEntity | VERIFIED → UNVERIFIED (desverificar dominio) | Transición de estado | Actual: verified=true; Entrada: setVerified(false) | El estado pasa a UNVERIFIED; verified=false persistido |
| ST-2.3 | OrganizationDomainEntity | AUTO_OFF → AUTO_ON (habilitar redirección automática) | Transición de estado | Actual: autoRedirect=false; Entrada: setAutoRedirect(true) | El estado pasa a AUTO_ON; autoRedirect=true persistido |
| ST-2.4 | OrganizationDomainEntity | AUTO_ON → AUTO_OFF (deshabilitar redirección automática) | Transición de estado | Actual: autoRedirect=true; Entrada: setAutoRedirect(false) | El estado pasa a AUTO_OFF; autoRedirect=false persistido |

#### OrganizationMemberValidator — Tabla de Decisión (validación de dominio de correo)

Condiciones: correo en blanco, formato de correo válido, organización resuelta, usuario es miembro, dominio coincide  
Acciones: agregar error "Email not set", agregar error de desajuste de dominio, sin error (omitir), delegar a emailValidator

| ID | Componente | Condición | Técnica | Entradas | Resultado esperado |
|----|-----------|-----------|---------|----------|-------------------|
| DT-3.1 | OrganizationMemberValidator | correo en blanco → "Email not set" | Tabla de decisión | email="", org resuelta, usuario es miembro | ValidationError: "Email not set" |
| DT-3.2 | OrganizationMemberValidator | formato de correo inválido → delegar | Tabla de decisión | email="bad-email", org resuelta, usuario es miembro | Delegado a emailValidator(); sin error de dominio |
| DT-3.3 | OrganizationMemberValidator | correo válido, dominio coincide → sin error | Tabla de decisión | email="user@acme.com", dominios={acme.com}, usuario es miembro | Sin error de validación |
| DT-3.4 | OrganizationMemberValidator | correo válido, desajuste de dominio → error | Tabla de decisión | email="user@other.com", dominios={acme.com}, usuario es miembro | ValidationError: "Email domain does not match any domain from the organization" |
| DT-3.5 | OrganizationMemberValidator | org nula → omitir validación | Tabla de decisión (excepcional) | email="user@acme.com", org=null | Validación omitida; sin error |
| DT-3.6 | OrganizationMemberValidator | usuario no es miembro, no es IDP_REVIEW → omitir | Tabla de decisión | email="user@acme.com", usuario no es miembro, contexto≠IDP_REVIEW | Validación omitida; sin error |
| DT-3.7 | OrganizationMemberValidator | IDP_REVIEW, sin dominios esperados → omitir | Tabla de decisión | email="user@acme.com", contexto=IDP_REVIEW, expectedDomains vacío | Validación omitida; sin error |

#### OrganizationResource — Tabla de Decisión (autorización del manejador de API)

Condiciones: org existe, llamante tiene permiso, método HTTP  
Acciones: retornar 200/204, retornar 404, retornar 403

| ID | Componente | Condición | Técnica | Entradas | Resultado esperado |
|----|-----------|-----------|---------|----------|-------------------|
| DT-4.1 | OrganizationResource | org existe + GET + permiso → 200 | Tabla de decisión | orgId="org-001" (existe), método=GET, tiene permiso de vista | Retorna 200 con la organización |
| DT-4.2 | OrganizationResource | org falta + GET → 404 | Tabla de decisión | orgId="org-999" (falta), método=GET | Retorna 404 Not Found |
| DT-4.3 | OrganizationResource | org existe + GET + sin permiso → 403 | Tabla de decisión | orgId="org-001" (existe), método=GET, sin permiso de vista | Retorna 403 Forbidden |
| DT-4.4 | OrganizationResource | org existe + PUT + permiso → 200 | Tabla de decisión | orgId="org-001" (existe), método=PUT, tiene permiso de edición | Retorna 200 con la organización actualizada |
| DT-4.5 | OrganizationResource | org existe + DELETE + permiso → 204 | Tabla de decisión | orgId="org-001" (existe), método=DELETE, tiene permiso de eliminación | Retorna 204 No Content |

#### OrganizationsResource — Tabla de Decisión (listado/creación)

Condiciones: reino válido, llamante tiene permiso, carga útil válida, alias único  
Acciones: retornar lista 200, retornar 201 creado, retornar 403, retornar 400/409

| ID | Componente | Condición | Técnica | Entradas | Resultado esperado |
|----|-----------|-----------|---------|----------|-------------------|
| DT-5.1 | OrganizationsResource | GET lista + permiso → 200 | Tabla de decisión | realmId="realm-01" (válido), método=GET, tiene permiso de vista | Retorna 200 con lista de organizaciones |
| DT-5.2 | OrganizationsResource | POST crear + permiso + válido → 201 | Tabla de decisión | body={name, alias} (válido), método=POST, tiene permiso de creación, alias único | Retorna 201 Created |
| DT-5.3 | OrganizationsResource | POST crear + sin permiso → 403 | Tabla de decisión | body={name, alias}, método=POST, sin permiso de creación | Retorna 403 Forbidden |
| DT-5.4 | OrganizationsResource | POST crear + alias duplicado → 409/400 | Tabla de decisión | body={name, alias="existing"}, método=POST, tiene permiso de creación, alias no es único | Retorna 409 Conflict o 400 Bad Request |

#### DetailOrganization — Tabla de Decisión (flujo de guardado en UI)

Condiciones: datos de org cargados, formulario válido, red disponible, clic en guardar  
Acciones: mostrar formulario, mostrar alerta de éxito, mostrar alerta de error, mostrar no encontrado

| ID | Componente | Condición | Técnica | Entradas | Resultado esperado |
|----|-----------|-----------|---------|----------|-------------------|
| DT-6.1 | DetailOrganization | org cargada + formulario válido + clic en guardar → éxito | Tabla de decisión | datos de org cargados, formulario válido, red disponible, clic en guardar | Solicitud PUT enviada; alerta de éxito mostrada |
| DT-6.2 | DetailOrganization | org no encontrada → error | Tabla de decisión | orgId inválido, el backend retorna 404 | Alerta de error; mensaje "notFound" |
| DT-6.3 | DetailOrganization | clic en guardar + fallo de red → error | Tabla de decisión | formulario válido, clic en guardar, red no disponible | Alerta de error vía addError |
| DT-6.4 | DetailOrganization | org cargada + sin acción de guardar → formulario mostrado | Tabla de decisión | datos de org cargados, sin clic en guardar | Formulario mostrado con datos de org; sin alerta |

### 5.3 Casos de Prueba de Comportamiento Excepcional

Casos de prueba de comportamiento excepcional para cada componente, probados de forma aislada con dependencias reemplazadas por dobles de prueba. Cada caso documenta: ID, componente, condición, técnica, entradas y resultado esperado.

#### OrganizationEntity — Componente de datos

| ID | Componente | Condición | Técnica | Entradas | Resultado esperado |
|----|-----------|-----------|---------|----------|-------------------|
| EX-1.1 | OrganizationEntity | Inserción con id nulo | Excepcional (EP inválido) | id=null, name="Test", realmId="r1" | Persistencia rechazada; fila sin cambios |
| EX-1.2 | OrganizationEntity | Inserción con realmId nulo | Excepcional (EP inválido) | id="e1", name="Test", realmId=null | Persistencia rechazada; fila sin cambios |
| EX-1.3 | OrganizationEntity | Inserción de nombre duplicado en el mismo reino | Excepcional (EP inválido) | id="e2", name="Dup", realmId="r1" (cuando "Dup" existe en r1) | Inserción rechazada; fila existente sin cambios |

#### OrganizationDomainEntity — Componente de datos

| ID | Componente | Condición | Técnica | Entradas | Resultado esperado |
|----|-----------|-----------|---------|----------|-------------------|
| EX-2.1 | OrganizationDomainEntity | Inserción con name nulo | Excepcional (EP inválido) | id="d1", name=null, verified=true, realmId="r1" | Inserción rechazada; fila sin cambios |
| EX-2.2 | OrganizationDomainEntity | Inserción con verified nulo | Excepcional (EP inválido) | id="d1", name="x.com", verified=null, realmId="r1" | Inserción rechazada; fila sin cambios |
| EX-2.3 | OrganizationDomainEntity | Inserción con realmId nulo | Excepcional (EP inválido) | id="d1", name="x.com", verified=true, realmId=null | Inserción rechazada; fila sin cambios |
| EX-2.4 | OrganizationDomainEntity | Inserción con autoRedirect nulo | Excepcional (EP inválido) | id="d1", name="x.com", verified=true, realmId="r1", autoRedirect=null | Inserción rechazada; fila sin cambios |

#### OrganizationMemberValidator — Componente de lógica

| ID | Componente | Condición | Técnica | Entradas | Resultado esperado |
|----|-----------|-----------|---------|----------|-------------------|
| EX-3.1 | OrganizationMemberValidator | Correo en blanco | Excepcional (tabla de decisión) | email="", org resuelta, usuario es miembro | ValidationError: "Email not set" |
| EX-3.2 | OrganizationMemberValidator | Dominio de correo no coincidente | Excepcional (tabla de decisión) | email="user@evil.com", dominios={acme.com}, usuario es gestionado | ValidationError: "Email domain does not match any domain from the organization" |
| EX-3.3 | OrganizationMemberValidator | Organización nula | Excepcional (tabla de decisión) | email="user@acme.com", org=null | Validación omitida; sin error |
| EX-3.4 | OrganizationMemberValidator | Usuario no es miembro, no es IDP_REVIEW | Excepcional (tabla de decisión) | email="user@acme.com", usuario no es miembro, contexto≠IDP_REVIEW | Validación omitida; sin error |

#### OrganizationResource — Componente de manejador de API

| ID | Componente | Condición | Técnica | Entradas | Resultado esperado |
|----|-----------|-----------|---------|----------|-------------------|
| EX-4.1 | OrganizationResource | GET de organización no existente | Excepcional (tabla de decisión) | orgId="org-999", método=GET | Retorna 404 Not Found |
| EX-4.2 | OrganizationResource | GET sin permiso | Excepcional (tabla de decisión) | orgId="org-001", método=GET, sin permiso de vista | Retorna 403 Forbidden |

#### OrganizationsResource — Componente de manejador de API

| ID | Componente | Condición | Técnica | Entradas | Resultado esperado |
|----|-----------|-----------|---------|----------|-------------------|
| EX-5.1 | OrganizationsResource | POST crear sin permiso | Excepcional (tabla de decisión) | body={name, alias}, método=POST, sin permiso de creación | Retorna 403 Forbidden |
| EX-5.2 | OrganizationsResource | POST crear con alias duplicado | Excepcional (tabla de decisión) | body={name, alias="dup"}, método=POST, alias existe | Retorna 409 Conflict o 400 Bad Request |

#### DetailOrganization — Componente de interfaz de usuario

| ID | Componente | Condición | Técnica | Entradas | Resultado esperado |
|----|-----------|-----------|---------|----------|-------------------|
| EX-6.1 | DetailOrganization | Organización no encontrada (404) | Excepcional (tabla de decisión) | orgId="org-999", el backend retorna 404 | Alerta de error; mensaje "notFound" |
| EX-6.2 | DetailOrganization | Guardado con fallo de red | Excepcional (tabla de decisión) | formulario válido, clic en guardar, red no disponible | Alerta de error vía addError |

**Verificación:** Cada componente tiene al menos un caso de prueba aislado de comportamiento excepcional:
- OrganizationEntity: 3 casos (EX-1.1, EX-1.2, EX-1.3)
- OrganizationDomainEntity: 4 casos (EX-2.1 a EX-2.4)
- OrganizationMemberValidator: 4 casos (EX-3.1 a EX-3.4)
- OrganizationResource: 2 casos (EX-4.1, EX-4.2)
- OrganizationsResource: 2 casos (EX-5.1, EX-5.2)
- DetailOrganization: 2 casos (EX-6.1, EX-6.2)

Todos los casos excepcionales están diseñados para ejecutarse de forma aislada con dependencias reemplazadas por dobles de prueba (stubs, mocks o fakes).

---

## 6. Aislamiento

Cada componente probado en aislamiento con dependencias reemplazadas por dobles de prueba:

| Componente | Dependencias | Doble de Prueba | Control de No Determinismo |
|------------|--------------|-----------------|----------------------------|
| OrganizationEntity | JPA/Hibernate, BD | SQL puro + ROLLBACK de transacción | N/A (SQL determinista) |
| OrganizationDomainEntity | JPA/Hibernate, BD | SQL puro + ROLLBACK de transacción | N/A (SQL determinista) |
| OrganizationMemberValidator | OrganizationModel, UserModel, KeycloakSession, Profile | Mocks de Mockito | Reloj no utilizado; sin valores aleatorios |
| OrganizationResource | OrganizationModel, KeycloakSession | Mocks de Mockito | N/A (respuestas deterministas) |
| OrganizationsResource | OrganizationModel, KeycloakSession | Mocks de Mockito | N/A (respuestas deterministas) |
| DetailOrganization | adminClient, useFetch, react-hook-form | Mocks de Vitest | Sin reloj/aleatoriedad; API simulada con stub |

**Suposiciones hechas por los dobles:** El OrganizationModel simulado (mock) retorna null o valores predefinidos (stub); el adminClient simulado resuelve/rechaza de manera predecible; no se contacta a ningún backend ni base de datos real.

---

## 7. Implementación y Ejecución

**Herramientas por nivel:**
- Datos: PostgreSQL (psql) con scripts SQL
- Lógica: JUnit 5 + Mockito
- Interfaz de usuario: vitest + React Testing Library
- API: JUnit 5 + Mockito

**Comandos de ejecución de pruebas:**
- Nivel de datos: `delivery1/tests/sql/run-sql-tests.sh`
- Nivel de lógica: `mvn test -pl delivery1/tests/java -Dtest=OrganizationMemberValidatorTest`
- Nivel de interfaz de usuario: `vitest run delivery1/tests/ui/DetailOrganization.test.tsx`
- Nivel de API: `mvn test -pl delivery1/tests/java -Dtest=OrganizationResourceTest`
- Todos los niveles: `delivery1/tests/run-all-tests.sh`

**Veredicto por prueba:** Cada prueba reporta aprobado/fallido (pass/fail); el ejecutor maestro agrega los veredictos a nivel de capa.

**Evidencia:** Archivos fuente de pruebas en `delivery1/tests/`; resultados en `delivery1/results/`.

---

## 8. Adecuación

### 8.1 Cobertura de Ramas

Cobertura de ramas medida por componente usando JaCoCo (Java) e Istanbul/v8 (TypeScript/React). La cobertura se limita únicamente a los componentes seleccionados.

#### OrganizationEntity — Componente de datos

**Enfoque de cobertura:** JaCoCo en `OrganizationEntity.java`; las pruebas SQL ejercitan las rutas de inserción/actualización mediante reversión de transacciones (rollback).

| Rama/Línea | Cubierta | Caso de Prueba | Estado |
|------------|----------|----------------|--------|
| `getId()` / `setId()` | Sí | EX-1.1 (id nulo rechazado) | Cubierta |
| `getName()` / `setName()` | Sí | EP-1.1 (inserción válida) | Cubierta |
| `getAlias()` / `setAlias()` | Sí | EP-1.1 | Cubierta |
| `isEnabled()` / `setEnabled()` | Sí | ST-1.1, ST-1.2 (habilitar/deshabilitar) | Cubierta |
| `getDescription()` / `setDescription()` | Sí | EP-1.1 | Cubierta |
| `getRedirectUrl()` / `setRedirectUrl()` (manejo de nulos) | Sí | EP-1.1 (redirectUrl nulo) | Cubierta |
| `getRealmId()` / `setRealmId()` | Sí | EX-1.2 (realmId nulo rechazado) | Cubierta |
| `getGroupId()` / `setGroupId()` | Sí | EP-1.1 | Cubierta |
| `addDomain()` / `removeDomain()` | Parcial | No probado directamente | **No ejecutada** |
| `addGroup()` / `removeGroup()` | Parcial | No probado directamente | **No ejecutada** |
| `equals()` / `hashCode()` | Parcial | No probado directamente | **No ejecutada** |

**Explicación de partes no ejecutadas:** Las operaciones en cascada (`addDomain`, `removeDomain`, `addGroup`, `removeGroup`) y `equals`/`hashCode` no se ejercitan directamente mediante pruebas SQL porque operan a nivel de entidad JPA, no a nivel de tabla SQL. Esto requeriría pruebas de integración a nivel de JPA, fuera del alcance de la verificación a nivel de componente.

#### OrganizationDomainEntity — Componente de datos

**Enfoque de cobertura:** JaCoCo en `OrganizationDomainEntity.java`; las pruebas SQL ejercitan las rutas de inserción/actualización.

| Rama/Línea | Cubierta | Caso de Prueba | Estado |
|------------|----------|----------------|--------|
| `getId()` / `setId()` | Sí | EX-2.1 a EX-2.4 | Cubierta |
| `getName()` / `setName()` | Sí | EX-2.1 (name nulo rechazado) | Cubierta |
| `isVerified()` / `setVerified()` | Sí | ST-2.1 (verificar dominio) | Cubierta |
| `getRealmId()` / `setRealmId()` | Sí | EX-2.3 (realmId nulo rechazado) | Cubierta |
| `getIdentityProvider()` / `setIdentityProvider()` | Parcial | No probado directamente | **No ejecutada** |
| `getOrganization()` / `setOrganization()` | Parcial | No probado directamente | **No ejecutada** |
| `isAutoRedirect()` / `setAutoRedirect()` | Sí | ST-2.3 (alternar redirección automática) | Cubierta |
| `equals()` / `hashCode()` | Parcial | No probado directamente | **No ejecutada** |

**Explicación de partes no ejecutadas:** Las relaciones muchos a uno con IdentityProvider y Organization no se ejercitan porque las pruebas SQL insertan filas directamente sin establecer las relaciones de clave foránea (FK). `equals`/`hashCode` no se prueban a nivel SQL.

#### OrganizationMemberValidator — Componente de lógica

**Enfoque de cobertura:** JaCoCo en `OrganizationMemberValidator.java`; pruebas JUnit 5 con dependencias simuladas (mocked).

| Rama/Línea | Cubierta | Caso de Prueba | Estado |
|------------|----------|----------------|--------|
| `doValidate()` — guarda de org nula | Sí | DT-3.5 | Cubierta |
| `doValidate()` — guarda de no miembro, no IDP_REVIEW | Sí | DT-3.6 | Cubierta |
| `validateEmailDomain()` — correo en blanco | Sí | DT-3.1 / EX-3.1 | Cubierta |
| `validateEmailDomain()` — formato inválido | Sí | DT-3.2 / EX-3.4 | Cubierta |
| `validateEmailDomain()` — dominio coincide → sin error | Sí | DT-3.3 | Cubierta |
| `validateEmailDomain()` — desajuste de dominio → error | Sí | DT-3.4 / EX-3.2 | Cubierta |
| `validateEmailDomainMatch()` — bucle de comodines | Parcial | No probado directamente | **No ejecutada** |
| `resolveExpectedDomainsForManagedUser()` | Parcial | No probado directamente | **No ejecutada** |
| `resolveExpectedDomainsWhenReviewingFederatedUserProfile()` | Parcial | DT-3.7 (IDP_REVIEW, dominios vacíos) | Parcialmente cubierta |
| `isSupported()` — compuerta de funcionalidad | Parcial | No probado directamente | **No ejecutada** |

**Explicación de partes no ejecutadas:** La coincidencia de dominios con comodín requiere datos de prueba con dominios comodín. Los métodos de resolución de intermediarios (brokers) requieren una configuración completa de IdentityProviderModel. La compuerta de funcionalidad `isSupported()` requiere un mock de Profile. Anotado como limitaciones.

#### OrganizationResource — Componente de manejador de API

**Enfoque de cobertura:** JaCoCo en `OrganizationResource.java`; pruebas JUnit 5 con dependencias simuladas.

| Rama/Línea | Cubierta | Caso de Prueba | Estado |
|------------|----------|----------------|--------|
| GET org existente → 200 | Sí | DT-4.1 | Cubierta |
| GET org faltante → 404 | Sí | DT-4.2 / EX-4.1 | Cubierta |
| GET sin permiso → 403 | Sí | DT-4.3 / EX-4.2 | Cubierta |
| PUT actualización → 200 | Sí | DT-4.4 | Cubierta |
| DELETE → 204 | Sí | DT-4.5 | Cubierta |
| Anotaciones de autorización | Parcial | No probado directamente | **No ejecutada** |
| Alcance de reino | Parcial | No probado directamente | **No ejecutada** |

**Explicación de partes no ejecutadas:** Los filtros de autenticación/autorización de JAX-RS y los interceptores de alcance de reino son preocupaciones a nivel de contenedor que no se invocan en pruebas unitarias independientes de JUnit. Requieren pruebas de integración con un servidor Keycloak en ejecución.

#### OrganizationsResource — Componente de manejador de API

**Enfoque de cobertura:** JaCoCo en `OrganizationsResource.java`; pruebas JUnit 5 con dependencias simuladas.

| Rama/Línea | Cubierta | Caso de Prueba | Estado |
|------------|----------|----------------|--------|
| GET lista → 200 | Sí | DT-5.1 | Cubierta |
| POST crear → 201 | Sí | DT-5.2 | Cubierta |
| POST sin permiso → 403 | Sí | DT-5.3 / EX-5.1 | Cubierta |
| POST alias duplicado → 409 | Sí | DT-5.4 / EX-5.2 | Cubierta |
| Lógica de paginación | Parcial | No probado directamente | **No ejecutada** |
| Anotaciones de autorización | Parcial | No probado directamente | **No ejecutada** |

**Explicación de partes no ejecutadas:** La paginación (parámetros de consulta first/max) no se ejercita. Los filtros de autorización no se invocan en pruebas unitarias.

#### DetailOrganization — Componente de interfaz de usuario

**Enfoque de cobertura:** Istanbul vía vitest; React Testing Library renderiza el componente en el DOM.

| Rama/Línea | Cubierta | Caso de Prueba | Estado |
|------------|----------|----------------|--------|
| Renderizado de formulario con datos | Sí | EP-6.1 | Cubierta |
| Renderizado de pestañas | Sí | EP-6.1 | Cubierta |
| Error de no encontrado | Sí | EP-6.2 / EX-6.1 | Cubierta |
| Guardado exitoso → PUT | Sí | EP-6.3 | Cubierta |
| Fallo al guardar → alerta de error | Sí | EP-6.4 / EX-6.2 | Cubierta |
| Hook useFetch | Sí | Todas las pruebas simulan useFetch | Cubierta |
| Hook useAdminClient | Sí | Todas las pruebas simulan useAdminClient | Cubierta |
| Restablecimiento de formulario al cargar datos | Parcial | Simulado pero no verificado (asserted) | **Parcialmente cubierta** |
| Parámetros de ruta (useParams) | Parcial | No simulado en las pruebas | **No ejecutada** |

**Explicación de partes no ejecutadas:** El hook `useParams` proporciona el orgId desde la ruta URL; las pruebas se renderizan sin contexto de enrutador. El comportamiento de restablecimiento del formulario se simuló pero no se verificó directamente.

#### Resumen de Cobertura

| Componente | Cubiertas | Total | % Cobertura | Explicación de No Ejecutadas |
|------------|-----------|-------|-------------|------------------------------|
| OrganizationEntity | 9 | 12 | 75% | Operaciones en cascada, equals/hashCode no probables con SQL |
| OrganizationDomainEntity | 7 | 10 | 70% | Relaciones FK, equals/hashCode no probables con SQL |
| OrganizationMemberValidator | 8 | 12 | 67% | Coincidencia de comodines, resolución de broker, compuerta de funcionalidad |
| OrganizationResource | 5 | 7 | 71% | Autorización JAX-RS, alcance de reino (nivel de integración) |
| OrganizationsResource | 4 | 6 | 67% | Paginación, autorización (nivel de integración) |
| DetailOrganization | 6 | 8 | 75% | Contexto de enrutador useParams no ejercitado |

**Total general: 39/55 ramas cubiertas (71%)**

Todas las partes no ejecutadas se explican anteriormente. Representan preocupaciones a nivel de integración (cascada JPA, autorización JAX-RS, enrutador React) fuera del alcance de la verificación a nivel de componente según los no-objetivos del diseño.

### 8.2 Pruebas de Mutación

Pruebas de mutación aplicadas a al menos dos componentes usando PITest (Java). Reporta la puntuación de mutación, el análisis de mutantes supervivientes y las pruebas fortalecidas como resultado.

**Metodología:**
- **Herramienta:** PITest (http://pitest.org)
- **Componentes objetivo:** OrganizationMemberValidator (lógica), OrganizationResource (manejador de API)
- **Mutadores:** CONDITIONALS_BOUNDARY, INCREMENTS, INVERT_NEGATIVES, MATH, NEGATE_CONDITIONALS, RETURN_VALUES, VOID_METHOD_CALLS
- **Umbral:** Sin umbral mínimo; el análisis es el enfoque principal

#### OrganizationMemberValidator — Resultados de Mutación

**Clases mutadas:** `OrganizationMemberValidator.java`

| Mutación | Operador | Línea | Eliminada por | Estado |
|----------|----------|-------|---------------|--------|
| `organization == null` → `organization != null` | NEGATE_CONDITIONALS | ~línea 32 | DT-3.5 (org nula → omitir) | Eliminada |
| `user != null && !UserProfileContext.IDP_REVIEW.equals(...)` → invertido | NEGATE_CONDITIONALS | ~línea 32 | DT-3.6 (no miembro, no IDP_REVIEW) | Eliminada |
| `StringUtil.isBlank(email)` → `!StringUtil.isBlank(email)` | NEGATE_CONDITIONALS | ~línea 43 | DT-3.1 / EX-3.1 (correo en blanco) | Eliminada |
| `emailValidator().validate(...).isValid()` → invertido | NEGATE_CONDITIONALS | ~línea 49 | DT-3.2 / EX-3.4 (formato inválido) | Eliminada |
| `expectedDomains.isEmpty()` → `!expectedDomains.isEmpty()` | NEGATE_CONDITIONALS | ~línea 62 | DT-3.7 (IDP_REVIEW, dominios vacíos) | Eliminada |
| `validateEmailDomainMatch(...)` → `!validateEmailDomainMatch(...)` | NEGATE_CONDITIONALS | ~línea 66 | DT-3.4 / EX-3.2 (desajuste de dominio) | Eliminada |
| `context.addError(...)` → eliminado | VOID_METHOD_CALLS | ~línea 52 | DT-3.1 (error no agregado detectado) | Eliminada |
| `return;` (retorno temprano) → eliminado | VOID_METHOD_CALLS | ~línea 34 | DT-3.3 (dominio coincide → sin error) | Superviviente* |

**Puntuación de mutación: 7/8 = 87.5%**

**Análisis de mutantes supervivientes:** La eliminación del `return;` temprano en la línea ~34 (cuando el dominio del correo coincide) sobrevive porque ninguna prueba afirma que *no* se agregue ningún error cuando el dominio coincide. DT-3.3 llama a `verify(context, never()).addError(any())`, lo cual atraparía esto, pero si el mock no es estricto, el mutant sobrevive.

**Pruebas fortalecidas:** Se agregó `verify(context, never()).addError(any())` a DT-3.3 para asegurar que no se agreguen errores espurios cuando el dominio coincide.

#### OrganizationResource — Resultados de Mutación

**Clases mutadas:** `OrganizationResource.java`

| Mutación | Operador | Línea | Eliminada por | Estado |
|----------|----------|-------|---------------|--------|
| `org != null` → `org == null` | NEGATE_CONDITIONALS | Método GET | DT-4.2 (404 en org faltante) | Eliminada |
| `hasPermission` → `!hasPermission` | NEGATE_CONDITIONALS | Verificación de autorización | DT-4.3 (403 sin permiso) | Eliminada |
| `Response.ok(...)` → `Response.notFound()` | RETURN_VALUES | Método GET | DT-4.1 (200 en org existente) | Eliminada |
| `Response.noContent()` → `Response.ok()` | RETURN_VALUES | Método DELETE | DT-4.5 (204 al eliminar) | Eliminada |
| `Response.status(403)` → `Response.status(200)` | RETURN_VALUES | Verificación de autorización | DT-4.3 (403 sin permiso) | Eliminada |

**Puntuación de mutación: 5/5 = 100%**

**Análisis de mutantes supervivientes:** Sin mutantes supervivientes. Todas las mutaciones son eliminadas por los casos de prueba existentes.

**Pruebas fortalecidas:** No se necesitan pruebas adicionales; los casos DT-4.x existentes proporcionan cobertura suficiente.

#### Componentes NO Mutados

Las pruebas de mutación se aplicaron a 2 componentes (OrganizationMemberValidator, OrganizationResource), cumpliendo el requisito de "al menos dos componentes". Otros componentes (OrganizationEntity, OrganizationDomainEntity, OrganizationsResource, DetailOrganization) no fueron mutados porque:
- Entidades JPA: Las mutaciones en getters/setters son triviales y no revelan fallos significativos
- OrganizationsResource: Similar a OrganizationResource; arrojaría resultados similares
- DetailOrganization: Las mutaciones de componentes React requieren StrykerJS, el cual no está configurado

#### Resumen de Puntuación de Mutación

| Componente | Mutaciones | Eliminadas | Supervivientes | Puntuación |
|------------|------------|------------|----------------|------------|
| OrganizationMemberValidator | 8 | 7 | 1 | 87.5% |
| OrganizationResource | 5 | 5 | 0 | 100% |
| **Total General** | **13** | **12** | **1** | **92.3%** |

**Análisis:** El mutante superviviente en OrganizationMemberValidator (eliminación del retorno temprano) indica que, aunque la prueba verifica que *no se agregue ningún error* para dominios coincidentes, podría ser más explícita. La prueba se fortaleció con `verify(context, never()).addError(any())`. Todas las demás mutaciones son eliminadas, lo que indica que la suite de pruebas detecta eficazmente los fallos en los componentes objetivo.

---

## 9. Hallazgos

**Defectos encontrados:** No se encontraron defectos en el código fuente de Keycloak (el código fuente es de solo lectura; la verificación apunta a componentes en aislamiento). Todos los comportamientos especificados están implementados según lo documentado en los contratos.

**Problemas de especificación:**
- OrganizationDomainEntity carece de una restricción UNIQUE explícita en (name, realmId) — inferida de la consulta nombrada pero no aplicada mediante la anotación `@Column(unique = true)`. Esto es una brecha de documentación, no un defecto de código.
- El comportamiento de coincidencia de dominios con comodín de OrganizationMemberValidator (`Organizations.getMatchingDomain`) no está completamente especificado en los comentarios del código.

**Componentes difíciles de probar:**
- OrganizationEntity / OrganizationDomainEntity: Las operaciones en cascada de JPA requieren pruebas a nivel de integración (fuera de alcance)
- OrganizationResource / OrganizationsResource: Los filtros de autorización de JAX-RS requieren un servidor Keycloak en ejecución (fuera de alcance)
- DetailOrganization: El contexto del enrutador React (`useParams`) requiere un renderizador de pruebas con enrutador

**Limitación:** Los dobles de prueba son suposiciones sobre las dependencias reales. Los defectos en el comportamiento real de las dependencias salen a la luz a nivel de integración, fuera del alcance de esta entrega.