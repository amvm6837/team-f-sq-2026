# Copia entregable del test de UI (REQ-05)

`DetailOrganization.test.tsx` es una **copia**. Se ejecuta desde `keycloak/js/apps/admin-ui/src/organizations/`, junto al componente y con la configuración de vitest de admin-ui (jsdom). Así lo pide CLAUDE.md, regla 5.
Reemplaza el archivo de la entrega anterior: sus imports apuntaban a rutas inexistentes y no envolvía router, i18n ni providers.

Para ejecutarlo, desde `delivery1/`:

```
docker compose run --rm ui-tests test src/organizations/DetailOrganization.test.tsx
```
