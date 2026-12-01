# REQ-05 — UI: `DetailOrganization`

## Objetivo
Verificar la vista de detalle de una organización renderizada en un DOM, con el backend y los componentes hijos reemplazados por dobles (Lab 1 §6).

## Ubicación
- Componente: `keycloak/js/apps/admin-ui/src/organizations/DetailOrganization.tsx`
- Test: `keycloak/js/apps/admin-ui/src/organizations/DetailOrganization.test.tsx`, junto al componente, igual que el `OrganizationForm.test.tsx` existente, que sirve de patrón y de control positivo. Copia en `delivery1/tests/ui/`.
- Se reemplaza `delivery1/tests/ui/DetailOrganization.test.tsx`: sus imports y mocks apuntaban a rutas inexistentes y no envolvía router, i18n ni providers.
- Configuración: la de `admin-ui` (`vite.config.ts` → `test`, entorno `jsdom`). No crear una configuración paralela.

## Contrato (fuente: código; **[Suposición]** salvo que se cite la guía de admin console de Keycloak)
- Al montar, solicita la org con `findOne({ id })`, usando el `id` de la ruta.
- Si la org existe, el formulario de Settings muestra sus datos (nombre, alias, descripción…).
- Si la org no existe (respuesta vacía), se produce el error `notFound` gestionado por `useFetch`. Verificar en `@keycloak/keycloak-ui-shared` qué ve el usuario en ese caso y fijarlo como esperado.
- Guardar con éxito: `updateById({ id }, convertToOrg(valores))` y alerta `organizationSaveSuccess`.
- Guardar con fallo: `addError("organizationSaveError", error)`; no hay alerta de éxito.
- Reset: el formulario vuelve a los valores cargados.
- Pestañas: Settings, Attributes, Members, Groups, Domains, Identity providers, Events. Leer el resto del archivo para determinar cuáles dependen de `hasAccess(...)` y armar una tabla de decisión (permiso → pestaña visible o no).

## Dependencias y dobles
| Dependencia | Doble |
|---|---|
| `useAdminClient` (`../admin-client`) | `vi.mock`: `organizations.findOne` y `updateById` como `vi.fn` |
| `useAlerts` (`@keycloak/keycloak-ui-shared`) | mock parcial: `addAlert` y `addError` espiables; se conserva lo demás (`useFetch`, `FormSubmitButton`) real o se justifica lo contrario |
| `useRealm`, `useParams`, `useAccess` | stubs con realm, id y permisos fijos por caso |
| `react-i18next` | `t` devuelve la clave, para que el oráculo sea estable |
| Router (`RoutableTabs`, `useRoutableTab`) | envolver en un router de memoria con la ruta de edición |
| Hijos pesados (`MembersSection`, `GroupsSection`, `AdminEvents`, `IdentityProviders`, `DomainsTab`) | stubs que solo renderizan un marcador, porque no son la unidad bajo prueba |

Usar como base los helpers de test que ya tenga `admin-ui` (buscar en `src/` y `test/` antes de crear wrappers nuevos). Limpieza: `cleanup` y restaurar los mocks en cada test.

## Casos
| ID | Condición | Esperado |
|---|---|---|
| EP-6.1 | La org carga | se llama `findOne` con el id de la ruta; el campo nombre muestra el valor |
| EX-6.1 | La org no existe | comportamiento de error verificado en el contrato |
| EP-6.2 | Guardar con éxito | `updateById` llamado una vez con id y org convertida; `addAlert("organizationSaveSuccess")` |
| EX-6.2 | Guardar falla | `addError("organizationSaveError", err)`; `addAlert` no se llama |
| ST-6.1 | Reset después de editar | el campo vuelve al valor cargado (transición editado → original) |
| DT-6.x | Permisos × pestañas | visibles o no según la tabla |

## Oráculo
Consultas por rol, etiqueta o texto (React Testing Library), no por estructura del DOM (lección E3.2). Para las interacciones, verificar los argumentos de las llamadas.

## Criterios de aceptación
- [x] Los tests pasan con `ui-tests`; la salida y los reportes están en `results/`. Resultado: **12/12** (`results/latest/ui-junit.xml`, `results/latest/resumen.txt`, `results/ui-tests-REQ-05.log`).
- [x] Al quitar el `try/catch` de `save`, falla EX-6.2. Al pasar un id fijo a `findOne`, falla EP-6.1. Se documenta en REQ-08 y se revierte. E-U1 → solo EX-6.2 en FAIL. E-U2 → solo EP-6.1 en FAIL. Ambos revertidos y verificados contra HEAD (`results/ui-fallas-inyectadas.txt`).
- [x] `OrganizationForm.test.tsx` sigue pasando: 6/6 en la misma corrida que DetailOrganization (18/18 en total, `results/ui-tests-REQ-05.log`).

## Bitácora
- 2026-11-30 · **Contrato.** Se leyó `DetailOrganization.tsx` completo y, en `ui-shared`, `useFetch` y `ErrorBoundary`.
  Con la org inexistente, el usuario ve el `ErrorRenderer` de admin-ui con el mensaje `notFound` y el botón *reload*, en lugar del formulario.
  **Única pestaña condicionada:** *adminEvents* = `adminEventsEnabled && hasAccess("view-events")`; las otras 6 son fijas. Detalle en `evidence/diseno-REQ-05.md`.
- 2026-11-30 · **Decisión de dobles.** En vez de `vi.mock` del módulo `../admin-client`, el doble del cliente se inyecta por `AdminClientContext`, el mismo contexto que usa la app. Lo mismo para Realm, Access y ServerInfo.
  `useAlerts` y `useEnvironment` van como mock parcial de ui-shared; el resto de ui-shared es real.
  El router es un `MemoryRouter` real con la ruta de edición real. Los hijos pesados son stubs.
  admin-ui no tenía helpers de test reutilizables más allá del patrón de `SettingsCache.test.tsx`: `t` = clave y `Help`.
- 2026-11-30 · Primera corrida: 10 en rojo. El oráculo mostró en el DOM `i18n.exists is not a function`, es decir, que el doble de i18n estaba incompleto; se agregó `exists`.
  Segunda corrida → 10/10.
- 2026-11-30 · E-U1 (sin `try/catch`) → solo EX-6.2 en rojo. E-U2 (`id` fijo) → solo EP-6.1 en rojo. Ambos revertidos (`scripts/inyectar-falla.sh … ui`).
- 2026-11-30 · REQ-07 (cobertura) mostró sin ejecutar el `save` de la cabecera (l. 108). Se agregaron ST-6.3 (deshabilitar y confirmar) y ST-6.4 (cancelar).
  Primera versión: la consulta `getByRole("switch")` no encontraba nada, porque en PF5 el Switch es un `checkbox` con `aria-label`. Se corrigió → 12/12.
  E-U3 (la cabecera no guarda) → ST-6.3 en rojo. E-U4 (deshabilitar sin confirmar) → ST-6.3 y ST-6.4 en rojo.
- 2026-11-30 · `docker compose run --rm ui-tests test src/organizations/` → 18/18; incluye `OrganizationForm.test.tsx` 6/6 (`results/ui-tests-REQ-05.log`).
- 2026-11-30 · Se reemplazó `delivery1/tests/ui/DetailOrganization.test.tsx` por la copia del test nuevo (idéntica, verificada con `cmp`).
