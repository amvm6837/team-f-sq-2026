# REQ-02 — Estructura: componentes, conectores y sub-estructuras (PDF §3.1)

## Objetivo
Describir el sistema como componentes y conectores, elegir ≥4 sub-estructuras (al menos una con almacén de datos y una por red), justificarlas por riesgo y listar las no elegidas como riesgo residual.

## Insumos
- Tabla K1–K5 y validación de caminos en `../CLAUDE.md`.
- Código: `services/.../organization/admin/resource/*`, `services/.../organization/validator/OrganizationMemberValidator.java`, `services/.../email/DefaultEmailSenderProvider.java`, `services/.../authentication/actiontoken/inviteorg/InviteOrgActionTokenHandler.java`, `js/libs/keycloak-admin-client/src/resources/organizations.ts`, changelogs `model/jpa/src/main/resources/META-INF/jpa-changelog-2*.xml`.
- Doc: `docs/documentation/server_admin/topics/organizations/*.adoc`, `realms/email.adoc`.

## Tareas
1. **Diagrama** de componentes y conectores (estilo figura 3.1 del lab): Admin UI/`keycloak-admin-client`, Keycloak, PostgreSQL, servidor SMTP (externo, sustituido por Mailpit), IdP corporativo (externo, sustituido por un 2.º Keycloak), navegador como *driver*. Marcar qué es real y qué es sustituto, y el límite del sistema. Fuente editable versionada en `evidence/` (p. ej. Mermaid/draw.io) + PNG para el documento.
2. **Tabla de conectores**: conector, componentes que une, tipo, interfaz. Solo conectores **entre componentes** (no llamadas entre módulos de Keycloak).
3. **Selección** S1 (K1), S2 (K2 por contrato), S3 (K3), S4 (K4) + flujos. Por cada una: riesgo que mitiga, con evidencia del código/doc (p. ej. S1: límite de 255 impuesto solo por la BD; S3: envío síncrono, fila persistida antes del envío; S4: dos comportamientos según configuración; S2: cliente sin timeout).
4. **Riesgo residual**: S5 (Infinispan entre réplicas), federación LDAP de miembros, SAML como IdP de la org, eventos de administración, Account Console. Una línea de por qué no se eligen y qué podría fallar.
5. Declarar los **sustitutos** y la suposición que cada uno hace sobre el sistema real (Mailpit ≈ servidor SMTP corporativo; 2.º Keycloak ≈ IdP OIDC corporativo; Toxiproxy ≈ red degradada).

## Criterios de aceptación
- [x] Diagrama y tabla coinciden 1:1 (mismos K#, mismos nombres).
- [x] Cada riesgo citado tiene referencia `archivo:línea` o sección de doc verificable en la copia local.
- [x] Se cumple el mínimo del PDF: ≥4 sub-estructuras, una con almacén de datos, una por red.

## Entregable
`evidence/estructura-REQ-02.md` (+ diagrama). Alimenta la sección 3 del documento (REQ-13).

## Bitácora

- **2026-12-01** — Hecho (papel, sin ejecución). Entregable: `../evidence/estructura-REQ-02.md` + diagrama `../evidence/diagramas/componentes-conectores.{dot,png,svg}` (Graphviz; `dot -Tpng -Gdpi=150 …`). K1–K5 coinciden 1:1 entre diagrama y tabla; S1–S4 con riesgo y `archivo:línea` comprobados en `../../keycloak`; 6 sub-estructuras residuales. Hallazgos de lectura que cambian el diseño: el alias toma el nombre si no se envía y no admite espacios (`managing-organization.adoc:44`); `ORG_DOMAIN` no tiene restricción única sobre `NAME` aunque la doc dice que un dominio no se comparte. Detalle: `../bitacora/2026-12-01-req02-req03-req04.md`.
