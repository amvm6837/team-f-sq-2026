# REQ-09 — S2: contrato `keycloak-admin-client` ↔ Admin REST (K2), en ambos lados

## Objetivo
El *contract test* exigido por el PDF (§3.3), dirigido por el consumidor y verificado **en cada lado por separado**, como el Experimento 3 del laboratorio, implementado a mano (Pact no está en el repo).

## Artefactos
- `delivery2/contracts/organizations-api.json`: consumidor `admin-ui/keycloak-admin-client`, proveedor `keycloak`. Por interacción: `id` (C1…Cn), descripción, **estado del proveedor**, petición (método, ruta con plantillas `{realm}`/`{id}`, query, cuerpo o form-data), respuesta (estado, cuerpo de ejemplo) y `rules` (regex por campo). Comparación **por tipo**: el proveedor puede enviar más campos, nunca menos ni de otro tipo.
- Un solo archivo, leído por ambos lados vía variable de entorno `CONTRACT` (como el lab), para que el stub del consumidor no pueda desviarse de lo que verifica el proveedor.

## Interacciones mínimas
Listar organizaciones (vacía y con datos), obtener por id (existente / 404), crear (201 / 409 duplicado / 400 inválido), actualizar, borrar (204), `invite-user` (204; form-data con `email` y query `client_id`) y su error 409. Cada interacción declara las reglas que importan a la UI (p. ej. `enabled` booleano, `domains[].name`, `alias`).

## Lado proveedor (contenedor `it`)
- Test parametrizado por interacción: construye el estado con la API admin o JDBC, reproduce la petición contra el Keycloak efímero y compara estado + cuerpo con la función de *mismatches* por tipo y reglas. El mensaje de fallo nombra la interacción y la ruta JSON.
- Casos `A#` adicionales para respuestas que el contrato no cubre (lab E3.3): se decide el esperado desde la interfaz, no desde el código.

## Lado consumidor (servicio `ui-contract`, dentro de `js/apps/admin-ui`)
- Test vitest en un archivo **nuevo** (p. ej. `src/__integration__/organizations.contract.test.ts`), fuera de los archivos que corre D1.
- Para cada interacción: `fetch` reemplazado por un stub que responde lo del contrato; se invoca el método real de `keycloak-admin-client` (y, donde aporte, se renderiza el componente de organizaciones con los *wrappers* que ya usó D1); se verifica que la **petición** emitida coincide con la del contrato (método, ruta, query `client_id`, form-data) y que el resultado se interpreta bien (o que el error se muestra).
- **C-T** (tiempo): un `fetch` que nunca resuelve → se espera error visible en tiempo acotado. **Hipótesis**: hoy falla porque la Admin UI crea el cliente sin `timeout`. Si falla, se reporta como hallazgo y se muestra la corrección propuesta (sin dejarla aplicada en producción).

## Experimentos
- **E2.1** Renombrar un campo en la respuesta esperada del contrato (p. ej. `alias` → `slug`) → el proveedor se pone en rojo en las interacciones que lo usan, con un mensaje que nombra la interacción y la ruta JSON; observar y explicar qué hace el lado consumidor (si el código lee `alias`, también falla). Cambiar la respuesta real del proveedor exigiría reconstruir la imagen: solo si sobra tiempo.
- **E2.2** Contrato demasiado débil: añadir una regla de formato que el proveedor no cumple (elegir un campo real tras observar respuestas) → C# en rojo.
- **E2.3** Cambiar `keyTransform` `clientId → client_id` en el cliente (copia temporal) → el lado consumidor detecta la petición distinta.

## Criterios de aceptación
- [x] Ambos lados en verde con el código intacto, ejecutados por separado (proveedor sin Node; consumidor sin Keycloak).
- [x] E2.1–E2.3 documentados y revertidos.
- [x] El documento explica por qué K2 se verifica por contrato y K3/K4 con sustitutos (pregunta del lab).

## Bitácora

- **2026-12-01** — Hecho. Contrato `contracts/organizations-api.json` (16 interacciones). Proveedor: `bash scripts/suite.sh s2` → 16/16 PASS en 2 corridas. Consumidor: `bash scripts/s2-consumidor.sh` → 15/15 interacciones PASS + **C-T FAIL (H-8**: el cliente creado como en la Admin UI no termina nunca si Keycloak no responde; la corrección con `timeout: 5000` queda demostrada sin aplicarla). **Desvío**: el test consumidor vive en `contracts/consumer/` y no en `admin-ui/src/__integration__/`, para que ninguna corrida de vitest de D1 lo recoja; no se añadió nada a `keycloak/`. La ejecución corrigió 3 errores del contrato en papel (barra final, `null` en 404, campo opcional) y confirmó PC-1, PC-3 y que PC-2 es solo documental. E2.1 → C1b y C4 en rojo en el proveedor; E2.2 → C4; E2.3 → C5 en el consumidor (revertido, `git diff` vacío). Detalle: `../evidence/s2-REQ-09.md`, `../bitacora/2026-12-01-req07-req08-req09.md`.
