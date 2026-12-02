// Configuración de vitest SOLO para el lado consumidor del contrato K2 (REQ-09).
// Vive en delivery2/ (no en keycloak/js/apps/admin-ui) para que ninguna corrida de vitest de D1
// lo recoja. Se ejecuta con el vitest instalado en admin-ui:
//   cd /workspace/keycloak/js/apps/admin-ui
//   node_modules/.bin/vitest run --config /workspace/delivery2/contracts/consumer/vitest.config.mjs
// Sin imports: desde esta carpeta no se resuelve "vitest/config" (no hay node_modules aquí).
export default {
  root: "/workspace/delivery2/contracts/consumer",
  test: {
    include: ["*.contract.test.ts"],
    environment: "node",
    globals: true,
    watch: false,
    testTimeout: 20000,
  },
  server: { fs: { strict: false } },
};
