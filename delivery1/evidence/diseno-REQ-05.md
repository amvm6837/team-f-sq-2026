# Diseño, contrato y aislamiento: UI `DetailOrganization` (REQ-05)

Es insumo para las secciones 4, 5, 6 y 9 del documento (REQ-09).
Las fuentes se marcan igual que en `diseno-REQ-02-03-04.md`.

**Ejecución:** `docker compose run --rm ui-tests test src/organizations/DetailOrganization.test.tsx`.
**Resultado:** 12/12 PASS (`results/latest/resumen.txt`, `results/latest/ui-junit.xml`).
Control positivo: `OrganizationForm.test.tsx` sigue en verde, 6/6 (`results/ui-tests-REQ-05.log`).

## 1. Contrato

| # | Pre/postcondición | Fuente |
|---|---|---|
| U1 | Al montarse, pide la org con `findOne({ id })`, donde `id` es el de la ruta `/:realm/organizations/:id/:tab/*` | [Código] `DetailOrganization.tsx:65-83`, `routes/EditOrganization.tsx` |
| U2 | Si la org existe, el formulario *Settings* muestra nombre, alias y descripción, y la cabecera muestra el nombre | [Código] **[Suposición]** |
| U3 | Si la org no existe (`findOne` resuelve `undefined`), el callback lanza `Error(t("notFound"))`. `useFetch` lo captura y llama a `showBoundary`, y `ErrorBoundaryFallback` reemplaza la vista por el `ErrorRenderer` de admin-ui: una alerta de peligro con el mensaje `notFound` y un botón *reload*. **El usuario no ve el formulario** | [Código] `ui-shared/src/utils/useFetch.ts`, `ErrorBoundary.tsx`; `admin-ui/src/App.tsx:26`, `components/error/ErrorRenderer.tsx` |
| U4 | Guardar con éxito → `updateById({ id }, convertToOrg(valores))` y `addAlert("organizationSaveSuccess")` | [Código] l. 55-63 |
| U5 | Guardar con fallo → `addError("organizationSaveError", error)` y ninguna alerta de éxito | [Código] l. 60-62 |
| U6 | *Reset* → el formulario vuelve a los valores cargados y *save* queda deshabilitado (el formulario no está *dirty*) | [Código] `form.reset()` y `FormSubmitButton` (`isDirty`) |
| U7 | Sin cambios, *save* está deshabilitado | [Código] `ui-shared/src/buttons/FormSubmitButton.tsx` |
| U8 | Deshabilitar desde la cabecera pide confirmación. Si se confirma, guarda con `enabled = false`; si se cancela, no guarda | [Código] `DetailOraganzationHeader.tsx` (`useConfirmDialog`) **[Suposición]** |
| U9 | Pestañas siempre visibles: settings, domains, attributes, members, groups e identityProviders. La pestaña *adminEvents* solo aparece si `realmRepresentation.adminEventsEnabled && hasAccess("view-events")` | [Código] l. 197-198. Es la única pestaña que depende de `hasAccess` |

## 2. Dobles (aislamiento)

| Dependencia | Doble | Suposición |
|---|---|---|
| Cliente admin (`useAdminClient`) | `organizations.findOne` / `updateById` como `vi.fn`, inyectados por **`AdminClientContext`**, el mismo contexto que usa la app | `findOne` resuelve la org o `undefined`; `updateById` resuelve o rechaza |
| `useAlerts` | `vi.mock` parcial de `@keycloak/keycloak-ui-shared`: `addAlert` y `addError` son espías | El resto del paquete es **real**: `useFetch`, `FormSubmitButton`, `TextControl`, `ErrorBoundary` y `Help` |
| `useEnvironment` | Stub `{ keycloak: { logout } }` | Solo lo usa `ErrorRenderer` |
| `RealmContext`, `AccessContext`, `ServerInfoContext` | Proveedores con valores fijos por caso | `hasAccess` concede exactamente los permisos indicados; no hay pestañas dinámicas ni features |
| `react-i18next` | `t` devuelve la clave e `i18n.exists` devuelve `false` | Oráculo estable, independiente del idioma |
| Router | `MemoryRouter` **real** con la ruta de edición real | El `id` sale de la URL, igual que en producción |
| Hijos pesados: `DomainsTab`, `IdentityProviders`, `MembersSection`, `GroupsSection`, `AdminEvents` | Stubs que renderizan un marcador | No son la unidad. Con `mountOnEnter` solo se monta la pestaña activa |
| Cabecera, formulario, pestañas y diálogo de confirmación | **Reales** | Forman parte de la vista bajo prueba |

**Limpieza:** `cleanup()` y `vi.clearAllMocks()` en `afterEach`.
**Oráculo:** consultas por rol, etiqueta o texto (`getByRole("textbox", { name: /^name/ })`, `getByRole("tab")`, `getByRole("button", { name: "save" })`), nunca por estructura del DOM. En las interacciones se verifican los argumentos exactos de las llamadas.

## 3. Casos

| ID | Técnica | Condición | Esperado |
|---|---|---|---|
| EP-6.1 | EP | La org carga | `findOne` 1 vez con `{ id: "org-42" }` (el id de la ruta); nombre, alias y descripción visibles; encabezado "Acme" |
| EX-6.1 | Excepcional | `findOne` → `undefined` | Texto `notFound` y botón *reload*; no hay campo *name*; `updateById` no se llama |
| EP-6.2 | EP | Editar la descripción y guardar | `updateById` 1 vez con `({ id }, org convertida)`, con dominios y atributos convertidos; `addAlert("organizationSaveSuccess")`; sin `addError` |
| EX-6.2 | Excepcional | `updateById` rechaza | `addError("organizationSaveError", error)`; `addAlert` no se llama |
| ST-6.1 | Transición de estado | cargado → editado → *reset* | Vuelve al nombre y la descripción originales; *save* deshabilitado |
| ST-6.2 | Transición de estado | Recién cargado (sin cambios) | *save* deshabilitado; un clic no llama a `updateById` |
| ST-6.3 | Transición de estado (REQ-07) | habilitada → deshabilitar en la cabecera → confirmar | `updateById` con `enabled: false`; alerta de éxito |
| ST-6.4 | Transición de estado (REQ-07) | habilitada → deshabilitar → cancelar | No se guarda; el switch sigue marcado |
| DT-6.1…6.4 | Tabla de decisión | (`adminEventsEnabled`, `view-events`) ∈ {(sí,sí), (sí,no), (no,sí), (no,no)} | Solo (sí,sí) muestra *adminEvents*; las 6 pestañas fijas aparecen siempre, en el mismo orden |

## 4. "Romper a propósito"

Fuente: `results/ui-fallas-inyectadas.txt`. Todas las mutaciones se revirtieron y se verificaron contra HEAD.

| Exp. | Falla inyectada en producción | Casos en rojo |
|---|---|---|
| E-U1 | Se quita el `try/catch` de `save` | EX-6.2 |
| E-U2 | `findOne({ id: "fixed-id" })` | EP-6.1 |
| E-U3 | La cabecera deja de guardar (`save={() => {}}`) | ST-6.3 |
| E-U4 | La cabecera deshabilita sin confirmar | ST-6.3 y ST-6.4 |

## 5. Hallazgos

- **H-U1:** cuando la org no existe, el usuario ve el mensaje crudo de la clave i18n `notFound` dentro del `ErrorRenderer` genérico ("reload").
  No hay una vista específica de "organización no encontrada" ni un enlace de vuelta al listado.
  Es un comportamiento verificado (EX-6.1), no un defecto confirmado.
- **H-U2:** la cabecera guarda con `form.getValues()` sin pasar por la validación del formulario (`handleSubmit`).
  Deshabilitar la org guarda también cualquier edición pendiente en *Settings*, aunque sea inválida.
  Se observa en el código (`DetailOrganization.tsx:108`); no se agregó un test que lo fije.
