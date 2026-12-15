# REQ-04 — Diseño de casos derivados de los contratos (PDF §3.3)

## Objetivo
Derivar los casos **antes de implementarlos** y documentarlos con: ID, sub-estructura, conector, aspecto, técnica, entradas, resultado esperado (+ cláusula de contrato que verifica).

## Mínimos del PDF y dónde se cubren
| Exigencia | Casos previstos |
|---|---|
| Prueba de conectividad por cada conector | D1 (K1), C1/A1 (K2), M1 (K3), I1 (K4) |
| Interfaz y datos, incluidos valores límite que cruzan el conector | D2–D7 (K2→K1), M2–M3, A# |
| Contrato en un conector, verificado en ambos lados | C# (K2): consumidor en `admin-ui`, proveedor contra Keycloak |
| Inyección de ≥3 fallas (parte que falla, parte que no responde, conexión cortada) | M4 SMTP rechaza, M5 SMTP no responde, I4 IdP caído, D8 BD caída/conexión cortada, C# Keycloak no responde (consumidor) |
| Dos flujos que crucen ≥3 componentes: principal y de error | B1 invitación completa; B2 broker con dominio ajeno |

## Casos candidatos (refinar con los contratos de REQ-03; los IDs finales deben coincidir con los tests)
| ID | Sub-est. | Conector | Aspecto | Técnica | Entrada | Esperado |
|---|---|---|---|---|---|---|
| D1 | S1 | K1 | Conectividad | Smoke | Keycloak arrancado contra PostgreSQL efímero | Tablas `org`, `org_domain`, `org_invitation` existen (oráculo JDBC) |
| D2 | S1 | K1 | Interfaz | Valores definidos de un lado y usados del otro | Crear org sin alias | 201; en `ORG`: `ALIAS = NAME`, `GROUP_ID` apunta a un grupo existente |
| D3/D4 | S1 | K2→K1 | Datos | Límite a través del conector | Nombre 255 / 256 | 255: 201 y `CHAR_LENGTH(NAME)=255`; 256: el esperado del contrato (400) y 0 filas nuevas |
| D5 | S1 | K1 | Datos | Ida y vuelta (codificación) | `Organización Ñandú ✓` | GET y BD devuelven el mismo texto |
| D6 | S1 | K1 | Datos | Límite | `description` 4000/4001, `redirectUrl` 2048/2049 | según contrato; BD coherente |
| D7 | S1 | K1 | Error | Duplicado | Mismo nombre dos veces | 409; 1 fila |
| D8 | S1 | K1 | Tiempo/concurrencia | Carrera forzada | N creaciones simultáneas del mismo nombre | exactamente 1 fila; respuestas ∈ {201, 409}, exactamente un 201 |
| D9 | S1 | K1 | Falla | Parte caída / conexión cortada (Toxiproxy) | BD detenida o `reset_peer` durante una operación | error 5xx acotado en tiempo; tras restaurar, sin filas parciales |
| M1 | S3 | K3 | Conectividad | Smoke | Invitar a un correo | Mailpit recibe 1 mensaje para ese destinatario |
| M2 | S3 | K3 | Interfaz+datos | Oráculo al otro lado | Email con mayúsculas/espacios | destinatario normalizado; el enlace contiene el realm y un token; `ORG_INVITATION.EMAIL` igual |
| M3 | S3 | K3 | Interfaz | Caso negativo | Invitar a alguien que ya es miembro / con invitación pendiente | 409 y **0** correos nuevos |
| M4 | S3 | K3 (+K1) | Falla | Parte que falla (Mailpit rechaza o SMTP caído) | Invitar | 500 según contrato; **estado de `ORG_INVITATION` según esperado decidido en REQ-03**; reintento posible |
| M5 | S3 | K3 | Falla/tiempo | Parte que no responde (Toxiproxy) | SMTP sin respuesta; timeout del realm reducido | Keycloak responde en ≤ timeout + margen |
| M6 | S3 | K3+K1 | Datos | Límite cruzado | `redirectUrl` de la org cerca de 2048 | enlace almacenado ≤ 2048 o error coherente **antes** de enviar correo (hipótesis a verificar) |
| I1 | S4 | K4 | Conectividad | Smoke | Configurar IdP en el realm consumidor | Discovery/endpoints del IdP alcanzables desde Keycloak |
| I2 | S4 | K4 (+K1) | Interfaz | Escenario feliz | Login por broker con email del dominio de la org | usuario creado, membresía en BD con tipo esperado |
| I3 | S4 | K4 | Interfaz/datos | Validación en revisión de perfil | Cambiar email a otro dominio en *review profile* | mensaje de error de dominio; sin membresía |
| I4 | S4 | K4 | Falla | Parte caída | IdP detenido durante el flujo | página de error; 0 usuarios y 0 membresías nuevas |
| C1…Cn | S2 | K2 | Contrato | Consumer-driven, comparación por tipo + reglas | Interacciones del contrato | ambos lados en verde |
| A# | S2 | K2 | Error | Respuestas no cubiertas por el contrato | 400/404/409 | código y `errorMessage` del contrato |
| C-T | S2 | K2 | Falla/tiempo | Parte que no responde (lado consumidor) | fetch que nunca responde | la UI/cliente muestra error en tiempo acotado (**hipótesis**: hoy no) |
| B1 | Flujo | K2,K1,K3 | Negocio | Escenario principal | Admin invita → correo → registro por navegador | miembro en BD, invitación eliminada, correo único |
| B2 | Flujo | K4,K1 | Negocio | Flujo de error | Broker con dominio ajeno (config fijada) | rechazo visible y 0 membresías |
| B3 | Flujo | K1,K3 | Negocio | Error alterno | Enlace de invitación revocada/vencida | página "stale link"; 0 membresías |

## Criterios de aceptación
- [x] Tabla final en `evidence/diseno-casos-REQ-04.md` con columnas exigidas + columna "cláusula".
- [x] Todos los mínimos del PDF cubiertos (tabla de arriba con IDs definitivos).
- [x] Ningún caso con esperado "lo que haga el sistema": el esperado sale del contrato, aunque luego el test lo contradiga (eso es un hallazgo).

## Bitácora

- **2026-12-01** — Hecho (papel, sin ejecución). Entregable: `../evidence/diseno-casos-REQ-04.md`. 46 casos definitivos (D1–D15, M1–M8, I1–I7, C1–C8, A1–A3, C-T, B1–B4), 27 P1. Mínimos del PDF cubiertos solo con P1; trazabilidad cláusula→caso 46/46 (comprobada con un script). Ajustes sobre los candidatos documentados en §1 del entregable. Detalle: `../bitacora/2026-12-01-req02-req03-req04.md`.
