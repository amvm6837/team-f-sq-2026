# REQ-10 — Flujos de negocio que cruzan ≥ 3 componentes

Equipo F · 2026-12-01 · Alimenta las **secciones 5, 6 y 8** del documento `team-F-p2` (REQ-13).
Casos: B1–B5 de `diseno-casos-REQ-04.md`. Código: `../it/src/test/java/team/f/it/flujos/FlujosTest.java`.
Comando: `bash scripts/suite.sh flujos` o `pwsh ./run-tests.ps1 -Suite flujos`.

## 1. Montaje

- **Driver del administrador**: cliente HTTP de la Admin REST.
- **Driver del usuario**: Playwright/Chromium (abrir el enlace del correo, registrarse, login por broker, revisión de perfil).
- **Oráculos**: el buzón (K3), la BD por JDBC (K1), `GET …/organizations/{id}/members` (K2) y lo que ve el usuario.
- **Evidencia por flujo** en la carpeta de la corrida: `B#-final.png`, `B#-trace.zip` (traza de Playwright con capturas e instantáneas DOM: `npx playwright show-trace B1-trace.zip`), `flujos-observado.txt` y los logs de Keycloak y del IdP.
- **IDs**: se conservan los definitivos de REQ-04. B4 (SMTP que no responde) cubre también el "B5" de la especificación de REQ-10. **B5** (BD caída al aceptar, el "B4" de la especificación) se añadió a la tabla de REQ-04 y va al final de la clase.
- B2 reutiliza la configuración fijada de K4 (`support/BrokerFixture`, extraída de S4 para que S4 y los flujos usen exactamente la misma).

## 2. Resultado con el sistema intacto

Corridas `../results/flujos/20261201-182030/`, `../results/20261201-182935/flujos/` y `../results/20261201-190519/flujos/` (estas dos, del runner de REQ-11): veredictos **idénticos**, **3 PASS y 2 FAIL**.

| ID | Componentes (conectores) | Veredicto | Observado (`flujos-observado.txt`) |
|---|---|---|---|
| **B1** principal | cliente admin, Keycloak, PostgreSQL, Mailpit, navegador (K2, K3, K1) | **FAIL → H-9** | 204; **1** correo; el usuario se registra por el enlace y termina en la consola de cuenta; **0** invitaciones pendientes; aparece en `GET …/members`. Pero la membresía es **`MANAGED`**, no `UNMANAGED`. |
| B2 error | navegador, Keycloak, IdP, PostgreSQL (K4, K1) | PASS | Revisión de perfil → `eve@otra.test` → "Email domain does not match any domain from the organization"; 0 usuarios y 0 membresías |
| B3 error alterno | cliente admin, Keycloak, PostgreSQL, Mailpit, navegador (K2, K3, K1) | PASS | Invitación revocada (`DELETE …/invitations/{id}` → 204) → el enlace muestra "The link you clicked is no longer valid…" sin formulario de registro; 0 membresías |
| **B4** falla (SMTP) | cliente admin, Keycloak, PostgreSQL, Mailpit, navegador (K2, K3, K1) | **FAIL → H-9** | SMTP sin respuesta → **500 "Failed to send invite email" en 2047 ms**, 0 invitaciones; al restaurar, el reintento da 204, llega 1 correo y el registro termina. Todo según el contrato salvo el tipo de membresía (`MANAGED`, el mismo motivo que B1). |
| B5 falla (BD) | navegador, Keycloak, PostgreSQL (K1) | PASS | Proxy de K1 deshabilitado justo al enviar el registro → "We are sorry… An internal server error has occurred" en **95 ms**; Keycloak vuelve al restaurar; **0 usuarios, 0 membresías, la invitación sigue pendiente**: sin datos a medias |

Las **aserciones de proceso** de B1 y B4 pasan: correo único, invitación borrada, miembro listado, falla acotada y reintento. Lo único que contradice el contrato es el tipo de membresía.

## 3. Hallazgo

| ID | Partes y conectores | Esperado (cláusula) | Observado | Causa |
|---|---|---|---|---|
| **H-9** | Navegador → Keycloak (registro), Keycloak → PostgreSQL (K1) | Aceptar una invitación produce una membresía `UNMANAGED` (K1-10; la documentación llama *unmanaged* a las cuentas que existen en el realm por sí mismas y *managed* a las federadas desde la organización: `managing-members.adoc:30-53`; aceptar por IdP o como usuario existente → `UNMANAGED`, `managing-members.adoc:111-113`, `InviteOrgActionTokenHandler.java:172`) | Un usuario **nuevo** que acepta registrándose queda **`MANAGED`** | `RegistrationUserCreation.java:369` llama a `addManagedMember`: en el código parece **intencional**, pero no está documentado. Consecuencias según la documentación de *managed*: borrar la organización o el miembro **borra la cuenta** del realm. Además, la misma invitación da tipos distintos según cómo se acepte. Se reporta como **inconsistencia entre la documentación (contrato) y el comportamiento**. |

## 4. Experimentos

| Exp. | Qué se rompe | Previsto | Observado | Carpeta |
|---|---|---|---|---|
| **E5.1** | En B1, el usuario se crea por la API admin en lugar de seguir el enlace (se salta la aceptación) | B1 en rojo: la invitación no se borra y no hay membresía | **B1 pasa de 1 a 3 discrepancias**: 0 membresías, **1 invitación pendiente**, no aparece en `GET …/members`. El resto de flujos no cambia. | `../results/flujos/20261201-182339-E5.1` |
| **E5.2** | Diagnóstico de B5 con los logs de Keycloak (lab E4.2) | — | `keycloak-compartido.log:315`: `ModelException: Database operation failed` en `LoginActionsService.processRegister → preHandleActionToken`. Keycloak valida el token de invitación contra la BD **antes** de crear al usuario; la falla ocurre ahí, la transacción se revierte y no queda nada a medias. Después, los `JDBCConnectionException` son los reintentos del oráculo de recuperación. | `../results/flujos/20261201-182030/keycloak-compartido.log` |

**Cada flujo se vio fallar** (matriz: [`../results/flujos/matriz-experimentos.txt`](../results/flujos/matriz-experimentos.txt)):
- B1 y B4: con el sistema intacto (H-9) y, B1, con E5.1.
- **B2 con E4.1** (organización sin dominio, `../results/flujos/20261201-192251-E4.1`): el usuario de dominio ajeno **entra** (1 usuario, 1 membresía).
- **B5 con E1.7** (K1 sin Toxiproxy, `../results/flujos/20261201-192419-E1.7`): la "caída" no llega a Keycloak y el registro se completa. Muestra que el inyector de fallas está en el camino.
- **B3 solo con E0.1** (ERROR del oráculo, `../results/flujos/*-E0.1`). Su regla (la invitación revocada invalida el enlace) la decide Keycloak al validar el token; ningún experimento del arnés la cambia sin tocar código de producción. Limitación declarada, como D6 y M5.

## 5. Por qué B1 y B2 no son pruebas de sistema (pregunta del laboratorio)

- **El objeto es la interacción**: el oráculo de B1 no es "el usuario ve su cuenta", sino lo que quedó al otro lado de cada conector. Exactamente 1 mensaje en el buzón (K3), la invitación borrada y la membresía en `USER_GROUP_MEMBERSHIP` con su tipo (K1), y la membresía visible por la Admin REST (K2). Una prueba de sistema miraría solo la interfaz externa.
- **Las partes externas están sustituidas**: el SMTP corporativo por Mailpit y el IdP corporativo por un 2.º Keycloak. Las fallas se inyectan **en los conectores** (Toxiproxy), cosa que una prueba de sistema contra el despliegue real no haría.
- **El entorno es efímero y lo crea el test**, con estado controlado por realm, no un despliegue real con datos, TLS y *hostname* fijo.

## 6. Cierre (estilo laboratorio §8)

| | Flujos B# |
|---|---|
| Conectores | K2, K3, K1 (B1, B3, B4, B5) y K4, K1 (B2) |
| Partes | Keycloak y PostgreSQL reales; SMTP e IdP sustituidos; navegador real (Chromium) |
| Oráculo | Buzón + BD + Admin REST + lo que ve el usuario (captura y traza) |
| Qué mostró | El flujo principal funciona de punta a punta, pero deja un tipo de membresía no documentado (H-9). Una falla en K3 se propaga al administrador como un 500 acotado sin dejar basura. Una falla en K1 en el momento de aceptar no deja datos a medias y la invitación sigue utilizable. Saltarse la aceptación se detecta (E5.1). |
| Qué no puede mostrar | Comportamiento bajo carga, varias réplicas de Keycloak, entregabilidad real de correo, navegadores distintos de Chromium, *hostname* fijo con TLS |
