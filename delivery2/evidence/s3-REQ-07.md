# REQ-07 — S3: Keycloak ↔ SMTP (K3), con Mailpit

Equipo F · 2026-12-01 · Alimenta las **secciones 6 y 8** del documento `team-F-p2` (REQ-13).
Casos: M1–M8 de `diseno-casos-REQ-04.md`. Contrato: `contratos-REQ-03.md` §4 (K3-##).
Código: `../it/src/test/java/team/f/it/s3/S3KeycloakSmtpTest.java`. Comando: `bash scripts/suite.sh s3`.
Todo lo que sigue sale de `../results/s3/`.

## 1. Montaje

- Keycloak entrega el correo a `toxiproxy:8667` → `mailpit:1025`. El `smtpServer` de cada realm de prueba apunta al proxy, así que las fallas de red se inyectan sin tocar Keycloak.
- **Driver**: `POST …/members/invite-user` con `application/x-www-form-urlencoded`, el tipo que declara la Admin REST. El tipo que usa el cliente JS (`multipart`) se verifica en S2/C5.
- **Oráculos**: el **buzón** de Mailpit (lado receptor de K3: destinatario real, cuerpo y enlace) y `ORG_INVITATION` por JDBC (K1). En M3, además, Playwright abre el enlace.
- **Aislamiento**: un realm nuevo por test, con su `smtpServer`; buzón vaciado; Toxiproxy y *chaos* de Mailpit reiniciados.
- **Pendiente de D-4 resuelto**: Mailpit `v1.33.1` **sí** tiene modo *chaos* (`MP_ENABLE_CHAOS=true` + `PUT /api/v1/chaos`). Así se inyecta "la parte rechaza" (550 en `RCPT TO`) sin detener el Mailpit compartido.

## 2. Resultado con el sistema intacto

Corridas `../results/s3/20261201-171747/` y `../results/s3/20261201-174047/`, con veredictos **idénticos**: **9 PASS y 1 FAIL**, 0 contenedores residuales, unos 62 s por corrida.
La corrida `20261201-171602` no cuenta: falló por errores del arnés (ver la bitácora).

| ID | Veredicto | Observado (`s3-observado.txt`) |
|---|---|---|
| M1 | PASS | 204 en unos 300 ms; **1** correo para `m1@acme.test` ("Invitation to join the acme organization") |
| M2 | PASS | Enviado `"  M2.User@ACME.test "` → destinatario real `m2.user@acme.test`; `ORG_INVITATION.EMAIL` igual |
| M3 | PASS | El enlace del correo es **igual** a `INVITE_LINK` en los dos casos. (a) Abre "Create an account to join the acme organization". (b) Abre "You are about to join organization acme". Capturas `M3a-registro.png`, `M3b-confirmar.png`. |
| M4 | PASS | 2.ª invitación → 409 `User already has a pending invitation`, sigue 1 correo; invitar a un miembro → 409 `User already a member of the organization`, 0 correos |
| M5 | PASS | 400 `Invalid email format`; 0 correos; 0 filas |
| M6 [rechaza] | PASS | *Chaos* 550 → **500** `Failed to send invite email`; **0** filas en `ORG_INVITATION`; reintento sano → 204 y 1 correo |
| M6 [no_esta] | PASS | Proxy SMTP deshabilitado → 500, 0 filas; reintento → 204 y 1 correo |
| M6 [conexion_cortada] | PASS | `reset_peer` → 500, 0 filas; reintento → 204 y 1 correo |
| M7 | PASS | SMTP sin respuesta, *timeouts* del realm = 2000 ms → **500 en 2040 ms** (límite 7000); 0 correos |
| **M8** | **FAIL → H-4** | Organización con `redirectUrl` de 2048 → **500**, pero **el correo SÍ se envió** (enlace de 3536 caracteres) y **0 filas** en `ORG_INVITATION` |

**Hipótesis de diseño resueltas**:
- **K3-07 (persistir y luego enviar)**: **no** queda una invitación huérfana tras un fallo de envío. La transacción hace *rollback* y el reintento funciona (M6, tres tipos de falla).
- **K3-09 (enlace de más de 2048)**: la hipótesis se **confirma**. El envío ocurre *antes* del *commit*, y el *commit* falla después (H-4).

## 3. Hallazgos

| ID | Partes y conectores | Esperado (cláusula) | Observado | Causa |
|---|---|---|---|---|
| **H-4** | Keycloak → SMTP (K3) y Keycloak → PostgreSQL (K1) | Nunca un correo enviado sin su invitación guardada (K3-09, [Equipo]) | La API responde 500, el invitado **recibe** un correo con un enlace de 3536 caracteres y la invitación **no existe** (0 filas): el enlace lleva a una invitación inexistente | `keycloak-compartido.log`: `value too long for type character varying(2048)` en `INVITE_LINK`, **después** del envío. El enlace lleva un JWT con la `redirectUri` de la organización, que admite 2048 por sí sola (`OrganizationInvitationResource.java:186-207,237-241`). |
| **H-5** | Keycloak → PostgreSQL (K1), entre dos tablas | La documentación pide registrar la `redirectUrl` de la organización como *redirect URI* válida del cliente `account` (`managing-organization.adoc:47`) | Registrar una URL de 2048 → **500** (`value too long for type character varying(255)`). Solo funciona con un comodín corto (`https://acme.test/*`). | `ORG.REDIRECT_URL` es `VARCHAR(2048)` (`jpa-changelog-26.0.0.xml:119`), pero `REDIRECT_URIS.VALUE` es `VARCHAR(255)` (`jpa-changelog-3.4.0.xml:44`). Dos límites para el mismo dato, en tablas distintas. |

## 4. Fallas inyectadas en K3 (≥ 2 pedidas)

| Falla | Mecanismo | Caso | Resultado |
|---|---|---|---|
| La parte rechaza | Mailpit *chaos*: 550 en `RCPT TO` | M6 [rechaza] | 500 en unos 27 ms; sin invitación pendiente |
| La parte no está | Proxy `smtp` deshabilitado (conexión rechazada) | M6 [no_esta] | 500 en unos 21 ms |
| Conexión cortada | Toxiproxy `reset_peer` | M6 [conexion_cortada] | 500 en unos 24 ms |
| La parte no responde | Toxiproxy `timeout` (sin saludo SMTP) + *timeouts* del realm a 2 s | M7 | 500 en 2040 ms (cumple K3-08) |

## 5. Experimentos (matriz: [`../results/s3/matriz-experimentos.txt`](../results/s3/matriz-experimentos.txt))

| Exp. | Qué se rompe | Previsto | Observado | Carpeta |
|---|---|---|---|---|
| **E3.1** | Puerto SMTP del realm sin servidor (`toxiproxy:8699`) | M1 en rojo | M1, M2, M3, M4 y M6 (los 3 modos) en rojo: 500 y buzón vacío. M5 sigue en verde (el 400 se decide antes de K3). **M8 pasa a verde**: sin envío no hay correo huérfano. Eso confirma que H-4 es exactamente "envío exitoso + *commit* fallido". | `20261201-174532-E3.1` |
| **E3.2** | *Timeouts* SMTP del realm a 30 s | M7 en rojo | **Solo M7** (además de M8, que ya estaba en rojo): Keycloak espera a la parte lenta | `20261201-174818-E3.2` |
| **E3.3** | El oráculo de M2 deja de normalizar el destinatario esperado | M2 en rojo | **Solo M2**: el destinatario real es `m2.user@acme.test` y no lo que se envió. Demuestra que el oráculo mira el buzón y no la petición. | `20261201-174958-E3.3` |
| E0.1 | Oráculo JDBC con 5432 | Los que usan JDBC | M2, M3, M5, M6, M8 en ERROR (respondió el otro PostgreSQL del host) | `20261201-180149-E0.1` |

Revertidos: cada experimento es una propiedad de la corrida (`-Dexperiment`). Sin ella, el realm usa el puerto 8667, *timeouts* de 2 s y el oráculo normalizado.

**Cada test de S3 se vio fallar**: M1, M3, M4, M6 con E3.1; M2 con E3.1 y E3.3; M7 con E3.2; M8 con el sistema intacto (H-4); **M5 solo con E0.1** (ERROR del oráculo). Igual que D6 en S1, su regla (formato del email) la decide Keycloak antes de cruzar K3.

## 6. Cierre de S3 (estilo laboratorio §8)

| | S3 |
|---|---|
| Conector | K3 (SMTP, externo), con Toxiproxy en el camino |
| La otra parte | Servidor SMTP sustituido por Mailpit (*chaos* para rechazos) |
| Oráculo | El buzón (destinatario real, cuerpo, enlace) + `ORG_INVITATION` |
| Qué mostró romperlo | El envío es síncrono y queda acotado por los *timeouts* del realm (E3.2). Un fallo de envío no deja basura (K3-07). Pero un fallo de **guardado después** del envío sí: el correo sale sin invitación (H-4). La URL de la organización tiene dos límites distintos en dos tablas (H-5). Un oráculo que mira solo la petición no detecta una normalización (E3.3). |
| Qué no puede mostrar | TLS/STARTTLS y autenticación SMTP, rechazos por políticas de un MTA real (SPF/DKIM, tamaño), colas y reintentos, entregabilidad real |
