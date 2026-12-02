# Cobertura de interacción — corrida `20261201-193625`

Generado por `scripts/cobertura.py` a partir de la evidencia de la corrida (no a mano). ✓ = PASS, ✗ = FAIL (hallazgo), ! = ERROR.

## K2 — operaciones de `keycloak-admin-client` (organizations.ts) observadas en el access log de Keycloak

**14 de 22 operaciones ejercitadas** (logs: flujos\keycloak-compartido.log, s1\keycloak-compartido.log, s1\keycloak-s1-fallas.log, s2-proveedor\keycloak-compartido.log, s3\keycloak-compartido.log, s4\keycloak-compartido.log).

| Operación del cliente | Método | Ruta | Peticiones | Códigos observados |
|---|---|---|---|---|
| `find` | GET | `…/organizations` | 5 | 200×5 |
| `count` | GET | `…/organizations/count` | 1 | 200×1 |
| `findOne` | GET | `…/organizations/{id}` | 11 | 200×10, 404×1 |
| `create` | POST | `…/organizations` | 108 | 200×1, 201×51, 400×3, 409×3, 500×50 |
| `delById` | DELETE | `…/organizations/{id}` | 1 | 204×1 |
| `updateById` | PUT | `…/organizations/{id}` | 10 | 204×9, 409×1 |
| `listMembers` | GET | `…/organizations/{orgId}/members` | 1 | 200×1 |
| `addMember` | POST | `…/organizations/{orgId}/members` | 4 | 201×3, 409×1 |
| `delMember` | DELETE | `…/organizations/{orgId}/members/{userId}` | 0 | **no ejercitada** |
| `getMember` | GET | `…/organizations/{orgId}/members/{userId}` | 0 | **no ejercitada** |
| `updateMembershipType` | PUT | `…/organizations/{orgId}/members/{userId}/membership-type` | 0 | **no ejercitada** |
| `memberOrganizations` | GET | `…/organizations/members/{userId}/organizations` | 0 | **no ejercitada** |
| `invite` | POST | `…/organizations/{orgId}/members/invite-user` | 23 | 204×14, 400×1, 409×2, 500×6 |
| `inviteExistingUser` | POST | `…/organizations/{orgId}/members/invite-existing-user` | 2 | 204×2 |
| `listIdentityProviders` | GET | `…/organizations/{orgId}/identity-providers` | 0 | **no ejercitada** |
| `linkIdp` | POST | `…/organizations/{orgId}/identity-providers` | 8 | 204×8 |
| `updateIdentityProviderLink` | PUT | `…/organizations/{orgId}/identity-providers/{alias}` | 8 | 204×8 |
| `unLinkIdp` | DELETE | `…/organizations/{orgId}/identity-providers/{alias}` | 0 | **no ejercitada** |
| `listInvitations` | GET | `…/organizations/{orgId}/invitations` | 2 | 200×2 |
| `findInvitation` | GET | `…/organizations/{orgId}/invitations/{invitationId}` | 0 | **no ejercitada** |
| `resendInvitation` | POST | `…/organizations/{orgId}/invitations/{invitationId}/resend` | 0 | **no ejercitada** |
| `deleteInvitation` | DELETE | `…/organizations/{orgId}/invitations/{invitationId}` | 1 | 204×1 |

Peticiones a rutas de organizaciones que **no** corresponden a ninguna operación del cliente:

- `GET /admin/realms/{realm}/orgs/{id}/invitations` → 404 ×1

## K1 — filas por tabla según PostgreSQL (`pg_stat_user_tables` al cerrar cada entorno)

Cada suite crea su propia BD; los números incluyen la migración de Liquibase y el usuario admin de arranque (p. ej. `realm`, `user_entity`).

| Entorno | org | org_domain | org_invitation | user_group_membership | keycloak_group | user_entity | federated_identity | redirect_uris | realm |
|---|---|---|---|---|---|---|---|---|---|
| `flujos/k1-estadisticas-compartido.tsv` | 5/0/5 | 1/0/1 | 4/4/4 | 2/0/2 | 5/5/5 | 3/5/2 | 0/0/0 | 19/0/16 | 6/25/5 |
| `s1/k1-estadisticas-compartido.tsv` | 61/3/14 | 1/0/1 | 0/0/0 | 1/0/1 | 63/17/14 | 2/2/1 | 0/0/0 | 42/0/39 | 14/57/13 |
| `s1/k1-estadisticas-s1-fallas.tsv` | 0/0/0 | 0/0/0 | 0/0/0 | 0/0/0 | 0/0/0 | 1/1/0 | 0/0/0 | 12/0/9 | 4/17/3 |
| `s2-proveedor/k1-estadisticas-compartido.tsv` | 14/1/14 | 13/0/13 | 3/3/3 | 1/0/1 | 14/14/14 | 3/3/2 | 0/0/0 | 51/0/48 | 17/69/16 |
| `s3/k1-estadisticas-compartido.tsv` | 11/1/11 | 0/0/0 | 9/8/8 | 1/0/1 | 11/11/11 | 3/3/2 | 0/0/0 | 35/0/33 | 11/45/10 |
| `s4/k1-estadisticas-compartido.tsv` | 7/0/7 | 7/0/7 | 1/1/1 | 2/0/2 | 7/7/7 | 3/4/2 | 2/0/2 | 31/0/28 | 8/33/7 |

Formato de cada celda: insert/update/delete. Una tabla con 0/0/0 en todos los entornos no fue tocada por ninguna prueba.

Tablas de la interfaz de K1 sin escrituras en toda la corrida: ninguna.

## K3 — correos recibidos por tipo de plantilla (buzón de Mailpit)

| Suite | invitacion-registro | invitacion-usuario-existente | verificacion-email | invitacion-otro | otro |
|---|---|---|---|---|---|
| flujos | 4 | 0 | 0 | 0 | 0 |
| s2-proveedor | 2 | 1 | 0 | 0 | 0 |
| s3 | 8 | 1 | 0 | 0 | 0 |
| s4 | 1 | 0 | 1 | 0 | 0 |

## K4 — endpoints del IdP por canal (access log del contenedor `idp`)

| Suite | Canal | Endpoint | Peticiones |
|---|---|---|---|
| flujos | back-channel (Keycloak → Toxiproxy → IdP) | `GET /realms/{realm}/protocol/openid-connect/certs` | 1 |
| flujos | back-channel (Keycloak → Toxiproxy → IdP) | `POST /realms/{realm}/protocol/openid-connect/token` | 1 |
| flujos | front-channel (navegador, puerto mapeado) | `GET /realms/{realm}/protocol/openid-connect/auth` | 1 |
| flujos | front-channel (navegador, puerto mapeado) | `POST /realms/{realm}/login-actions/authenticate` | 1 |
| s4 | back-channel (Keycloak → Toxiproxy → IdP) | `GET /realms/{realm}/.well-known/openid-configuration` | 1 |
| s4 | back-channel (Keycloak → Toxiproxy → IdP) | `GET /realms/{realm}/protocol/openid-connect/certs` | 5 |
| s4 | back-channel (Keycloak → Toxiproxy → IdP) | `POST /realms/{realm}/protocol/openid-connect/token` | 6 |
| s4 | front-channel (navegador, puerto mapeado) | `GET /realms/{realm}/protocol/openid-connect/auth` | 7 |
| s4 | front-channel (navegador, puerto mapeado) | `POST /realms/{realm}/login-actions/authenticate` | 6 |

## Flujos — identificados en REQ-02 / `CLAUDE.md` vs. ejecutados

| Flujo | Test | Veredicto |
|---|---|---|
| Invitar a un usuario nuevo → correo → registro → miembro (principal) | B1 | FAIL |
| Broker con email de dominio ajeno → rechazo → sin membresía (error) | B2 | PASS |
| Enlace de invitación revocada (error alterno) | B3 | PASS |
| Falla de SMTP durante la invitación | B4 | FAIL |
| Falla de PostgreSQL al aceptar | B5 | PASS |
| Invitar a un usuario existente → confirma por action token → miembro (M3b solo abre la página de confirmación) | — | **no cubierto** |
| Invitación vencida (expiración) → enlace inválido | — | **no cubierto** |
| Broker con membresía MANAGED (cuenta federada desde la organización) | — | **no cubierto** |

## Matriz conector × aspecto (tabla de diseño + veredictos de esta corrida)

| Conector | conectividad | interfaz | datos / límite | error | tiempo | falla | contrato | flujo |
|---|---|---|---|---|---|---|---|---|
| K1 | D1✓ | D2✓ D6✓ D15✓ M3✓ I2✓ I3✗ I4✓ I5✓ I7✗ | D3✓ D4✗ D5✓ D7✗ D8✗ D9✗ D10✓ M2✓ M8✗ I3✗ I4✓ | D10✓ D11✓ B2✓ B3✓ | D12✗ | D13✗ D14✓ M6✓ B4✗ B5✓ | — | B1✗ B2✓ B3✓ B4✗ B5✓ |
| K2 | C1✓ | D2✓ D6✓ D15✓ C2✓ C3✓ C5✓ C6✓ C7✓ C8✓ | D3✓ D4✗ D5✓ D7✗ D8✗ D9✗ D10✓ C4✓ | D10✓ D11✓ A1✓ A2✓ A3✓ B3✓ | D12✗ C-T✗ | C-T✗ B4✗ | C1✓ C2✓ C3✓ C4✓ C5✓ C6✓ C7✓ C8✓ A1✓ A2✓ A3✓ | B1✗ B3✓ B4✗ |
| K3 | M1✓ | M3✓ M4✓ M5✓ I5✓ I7✗ | M2✓ M8✗ | M4✓ M5✓ B3✓ | M7✓ | M6✓ M7✓ B4✗ B5✓ | — | B1✗ B3✓ B4✗ B5✓ |
| K4 | I1✓ | I2✓ I3✗ I4✓ I5✓ I7✗ | I3✗ I4✓ | B2✓ | — | I6✓ | — | B2✓ |
| K5 | — | — | — | — | — | — | — | — |

Celdas vacías (a explicar en el análisis): K1 × contrato, K3 × contrato, K4 × tiempo, K4 × contrato, K5 × conectividad, K5 × interfaz, K5 × datos / límite, K5 × error, K5 × tiempo, K5 × falla, K5 × contrato, K5 × flujo.

