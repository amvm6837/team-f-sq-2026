# REQ-07 — S3: Keycloak ↔ SMTP (K3), con Mailpit

## Objetivo
Verificar el envío de invitaciones a través de K3 con el **oráculo en el buzón** (lado receptor del conector) y en `ORG_INVITATION`, e inyectar fallas de la parte externa. Equivale al Experimento 2 del laboratorio (allí WireMock; aquí Mailpit, decisión D-4).

## Insumos
- `OrganizationInvitationResource` (`inviteUser`, `sendInvitation`), `DefaultEmailSenderProvider` (timeouts 158-160), plantilla `org-invite`.
- Configuración SMTP del realm (host = alias de Toxiproxy → Mailpit; `timeout`/`connectionTimeout` reducidos en los casos de tiempo).

## Casos
M1–M6 de REQ-04. Driver: cliente HTTP del test (`POST .../members/invite-user`, form-data).

## Inyección de fallas en K3
| Falla | Mecanismo | Caso |
|---|---|---|
| La parte rechaza | Modo *chaos* de Mailpit (si la versión fijada lo soporta; verificar en spike y documentar) **o** detener Mailpit | M4 |
| La parte no responde | Toxiproxy `timeout`/latencia sobre el proxy `smtp` | M5 |
| Conexión cortada | Toxiproxy `reset_peer` | M4 (variante) |

## Puntos de atención
- **Orden persistir/enviar**: la fila `ORG_INVITATION` se crea antes de enviar el correo y el commit ocurre después. M4 debe observar el estado de la BD tras el 500 y el resultado de un **reintento** (¿409 por invitación pendiente?). M6 observa si un enlace > 2048 rompe el commit después de enviar. Ambas son hipótesis hasta ejecutar.
- Las respuestas de error deben compararse con el contrato (código + `errorMessage`), no solo "falló".

## Experimentos
- **E3.1** Cambiar el puerto SMTP del realm a uno sin servidor → M1 rojo (la API responde 500; el buzón queda vacío).
- **E3.2** Subir el timeout SMTP del realm a un valor mayor que el umbral del test → M5 rojo (Keycloak queda esperando a la parte lenta).
- **E3.3** Invitar con un email con mayúsculas y quitar la normalización del oráculo → M2 detecta la diferencia (demuestra que el oráculo mira el destinatario real).

## Criterios de aceptación
- [x] Suite S3 verde con el sistema intacto (o rojo **documentado como hallazgo** si el sistema contradice el contrato decidido; en ese caso el test queda con el esperado del contrato y se reporta).
- [x] ≥2 fallas distintas inyectadas en K3 con evidencia.
- [x] E3.1–E3.3 documentados y revertidos.

## Bitácora

- **2026-12-01** — Hecho con M1–M8 de REQ-04 (los IDs finales; esta especificación usaba M1–M6). `bash scripts/suite.sh s3` → 9 PASS + 1 FAIL idénticos en 2 corridas (`results/s3/20261201-171747`, `…-174047`). 4 fallas en K3: Mailpit *chaos* 550 (el modo *chaos* existe en v1.33.1: D-4 resuelto), proxy deshabilitado, `reset_peer`, `timeout`. Persistir/enviar: sin invitación huérfana tras un fallo de envío (K3-07 se cumple). **H-4** (M8): el correo sale y después falla el *commit* (`INVITE_LINK` > 2048). **H-5**: `ORG.REDIRECT_URL` 2048 vs `REDIRECT_URIS.VALUE` 255. E3.1, E3.2 y E3.3 ponen en rojo lo previsto (`results/s3/matriz-experimentos.txt`). Detalle: `../evidence/s3-REQ-07.md`, `../bitacora/2026-12-01-req07-req08-req09.md`.
