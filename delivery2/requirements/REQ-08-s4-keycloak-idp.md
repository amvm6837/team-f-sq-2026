# REQ-08 — S4: Keycloak ↔ IdP externo por OIDC (K4)

## Objetivo
Verificar el login por broker de una organización contra un **IdP en otro contenedor** (2.º Keycloak de la misma imagen), con Playwright como navegador (D-5), y el comportamiento del `OrganizationMemberValidator` de D1 ya integrado con sus vecinos reales.

## Configuración que el fixture debe fijar (y el documento declarar)
- Realm **proveedor** en el contenedor `idp`: cliente OIDC confidencial para el broker; usuarios con email de dominio de la org y de un dominio ajeno; `email_verified` controlado.
- Realm **consumidor** en `keycloak`: organización con dominio `D` vinculado al IdP; *auto-membership* y tipo de membresía explícitos; first-broker-login con **review profile** activo (para el contexto `IDP_REVIEW`); SMTP hacia Mailpit (la membresía por dominio exige email verificado, doc *authenticating-members* paso 4).
- Las dos variantes de "dominio ajeno" de `../CLAUDE.md` (S4) se modelan como casos distintos, cada uno con su configuración.

## Dificultad conocida: dos canales, dos direcciones
El navegador (en el contenedor `it`) llega al IdP por `host.docker.internal:<puerto mapeado>`; Keycloak llega al IdP por el alias interno `idp:8080`. Hay que resolverlo **sin puertos fijos**, por ejemplo:
- `authorizationUrl` del broker = URL mapeada (conocida después de arrancar `idp`, antes de configurar el broker);
- `tokenUrl`/`jwksUrl`/`userInfoUrl` = alias interno;
- emisor (`issuer`) coherente con el canal que emite el token, y validación de emisor configurada en consecuencia;
- hostname dinámico/no estricto en ambos servidores.
Hacer un **spike** con un único login feliz antes de escribir I2–I4; documentar la configuración que funcionó y por qué. Si no se logra, es un hallazgo de verificabilidad (PDF §4.1 sección 8: "interacciones difíciles de verificar") y se evalúa el plan B de REQ-01.

## Casos
I1–I4 de REQ-04. Oráculos: BD (usuario/membresía en `USER_GROUP_MEMBERSHIP` del grupo interno de la org; `FEDERATED_IDENTITY`), lo que ve el usuario (texto de error en la página), API admin de ambos servidores.

## Fallas
- **I4** IdP detenido a mitad del flujo (después de la redirección, antes del intercambio de código) → página de error de Keycloak; 0 usuarios y 0 membresías.
- (Opcional) latencia en el back-channel con Toxiproxy delante de `idp` → tiempo de respuesta acotado o hallazgo si no lo está.

## Experimentos
- **E4.1** Quitar el dominio de la organización → I3 debe cambiar de comportamiento (sin dominios, el validador no rechaza): el test se pone en rojo.
- **E4.2** Apuntar `tokenUrl` a la URL mapeada en lugar del alias interno → falla de conectividad K4 (I1/I2 rojos); muestra que el contrato tiene dos canales.
- **E4.3** Revisar los logs de ambos contenedores para un I4 fallido (diagnóstico, como E4.2 del lab).

## Criterios de aceptación
- [ ] Spike documentado (configuración de canales) en `results/`.
- [ ] I1–I4 ejecutados con veredicto por test; evidencias de pantalla (captura/trace de Playwright) guardadas para los casos de error.
- [ ] E4.1–E4.3 documentados y revertidos.

## Bitácora
