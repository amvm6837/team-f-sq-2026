# REQ-10 — Flujos de negocio que cruzan ≥3 componentes

## Objetivo
Verificar funciones de negocio (no conectores aislados) con todo integrado, como el Experimento 4 del laboratorio: un escenario principal y un flujo de error, más fallas que se propagan a través de varios conectores.

## Flujos
| ID | Flujo | Componentes / conectores | Oráculo |
|---|---|---|---|
| B1 (principal) | Admin invita a un usuario nuevo → llega el correo → el usuario abre el enlace en el navegador, se registra → queda como miembro | Keycloak, PostgreSQL, Mailpit, navegador; K2, K3, K1 | Exactamente 1 correo; fila en `USER_GROUP_MEMBERSHIP` del grupo interno de la org con `MEMBERSHIP_TYPE` según contrato; 0 filas en `ORG_INVITATION` para esa invitación; el miembro aparece en `GET .../members` |
| B2 (error) | Login por broker con email de un dominio que no pertenece a la org, con la configuración fijada en REQ-08 | IdP, Keycloak, PostgreSQL, navegador; K4, K1 | Mensaje visible al usuario; 0 membresías; (según variante) usuario no creado |
| B3 (error alterno) | Abrir un enlace de invitación ya revocada (`DELETE .../invitations/{id}`) | Keycloak, PostgreSQL, Mailpit | Página de enlace inválido; 0 membresías |
| B4 (falla en una parte) | Durante B1, PostgreSQL detenido al aceptar la invitación | Keycloak, PostgreSQL | Error visible, sin membresía parcial al restaurar; **último test de la clase** |
| B5 (falla en el conector) | Durante B1, SMTP no responde (Toxiproxy) | Keycloak, Mailpit | La API responde en tiempo acotado y el estado de la invitación es coherente con el contrato de K3 |

B1 y B2 son los dos obligatorios del PDF; B3–B5 refuerzan la inyección de fallas.

## Driver
Playwright para todo lo que hace el usuario (abrir enlace, formularios de registro/login/revisión de perfil); cliente HTTP para lo que hace el administrador. Los pasos del navegador guardan *trace*/capturas en `results/<corrida>/` cuando fallan.

## Puntos de atención
- El enlace del correo apunta a la URL que Keycloak considera su hostname: debe ser alcanzable desde el navegador (hostname dinámico; ver REQ-05). Si no lo es, es un hallazgo de entorno, no se reescribe el enlace en el test sin documentarlo.
- Explicar en el documento por qué B1/B2 **no** son pruebas de sistema (pregunta del lab): las partes externas están sustituidas y el objeto es la interacción.

## Experimentos
- **E5.1** Saltar el paso de aceptación (registrar al usuario por la API admin en lugar de usar el enlace) → B1 en rojo por la invitación que no se elimina y la membresía ausente.
- **E5.2** Diagnóstico de B4 con los logs de Keycloak (lab E4.2).

## Criterios de aceptación
- [ ] B1 y B2 verdes con el sistema intacto (o rojos documentados como hallazgo, con el esperado del contrato).
- [ ] B3–B5 ejecutados con veredicto por test.
- [ ] Evidencia de cada flujo (log + captura del estado final) en `results/`.

## Bitácora
