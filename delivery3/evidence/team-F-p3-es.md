# Entrega 3: Verificación funcional a nivel de sistema

**Software Quality 2026-II · Equipo F · Sistema bajo prueba: Keycloak (feature *Organizations*), desplegado y tratado como caja negra**

Todas las cifras y todos los veredictos salen de ejecuciones reales guardadas en `delivery3/results/`. Cada sección cita su archivo.
**Corrida de referencia**:
- despliegue limpio `results/referencia/despliegue.log` (`docker compose down -v` → `docker compose up -d --wait`, 31 s);
- suite `results/20261207-191148-referencia/`: 57 tests, **56 PASS, 1 FAIL**, 33,2 s.

Referencia metodológica: *Laboratory 3 — Functional System-Level Verification*.

---

## 1. Equipo

**Equipo F.**
Integrantes: **[COMPLETAR: nombres completos de los integrantes]**

---

## 2. Sistema de software

**Keycloak** es un servidor de gestión de identidad y acceso de código abierto: inicio de sesión único, OIDC/SAML, federación de usuarios, *identity brokering* y consola de administración.
La feature **Organizations** modela organizaciones dentro de un realm: miembros gestionados y no gestionados, dominios de correo, invitaciones por correo y vínculos con proveedores de identidad.
Es la misma feature de las entregas 1 (componente) y 2 (integración). Ahora se verifica el **sistema completo desplegado**, por sus puntos de entrada.

| Dato | Valor |
|---|---|
| Repositorio | https://github.com/keycloak/keycloak, rama `main` |
| Versión bajo prueba | commit [`d22c7c587818ecf3517c349e9efa199b24623bbe`](https://github.com/keycloak/keycloak/tree/d22c7c587818ecf3517c349e9efa199b24623bbe), `999.0.0-SNAPSHOT`. Es la misma copia de las entregas 1 y 2 |
| Imagen desplegada | `team-f/keycloak:999.0.0-SNAPSHOT-d22c7c58`, id `sha256:737499e3…`, construida en D2 desde la copia local (`delivery2/results/version-bajo-prueba.md`). Se reutiliza sin cambios (`results/version-bajo-prueba.md`) |
| Repositorio del equipo | `team-f-sq-2026`, carpeta `delivery3/` |

**Frontera del sistema** (`evidence/despliegue-REQ-01.md`):
- **Punto de entrada único**: Keycloak en `:8080` (host `localhost:18080`). Por ahí pasan la UI (Admin Console, login, registro y cuenta del realm) y la API (Admin REST).
- **Punto de observación**: Mailpit, que sustituye al servidor SMTP externo. Un correo enviado es una salida del sistema, como el *journal* de WireMock del laboratorio.
- **Interno**: PostgreSQL. Los tests nunca lo leen: el veredicto depende solo de lo observable.

---

## 3. Funcionalidades y requisitos

Detalle y fuentes: `evidence/requisitos-REQ-02.md`.

### 3.1 Funcionalidades elegidas por riesgo

| ID | Funcionalidad | Riesgo | Justificación |
|---|---|---|---|
| F1 | Crear una organización | Alto | Muchas reglas de entrada (nombre, alias); en D2 los límites dieron 500 |
| F2 | Gestionar dominios | Alto | El dominio decide la organización de un correo y el enrutamiento del login |
| F3 | Gestionar miembros | Alto | Quitar un miembro **gestionado borra la cuenta** |
| F4 | Invitar miembros por correo | **Muy alto** | Encadena tres partes (API, correo y navegador); en D2 tuvo dos defectos de integración |
| F5 | Habilitar / deshabilitar | Alto | Es control de acceso: quién puede entrar |
| F6 | Eliminar una organización | Alto | Borrado irreversible de cuentas gestionadas |

**No elegidas** (riesgo residual): IdP y enrutamiento por dominio, grupos de organización, atributos y *claims*.

### 3.2 Requisitos funcionales

Fuentes: `org.adoc` = `managing-organization.adoc`, `dom.adoc` = `managing-domains.adoc` y `mem.adoc` = `managing-members.adoc`, en `keycloak/docs/documentation/server_admin/topics/organizations/`.
**[Suposición]** marca lo que el equipo reconstruyó porque la documentación no lo dice.

| FR | Requisito | Fuente |
|---|---|---|
| FR-01 | Crear con nombre y, opcionalmente, alias, dominios y descripción; queda listada con esos datos. [Suposición] queda habilitada | `org.adoc:34-52`; habilitada: UI |
| FR-02 | El nombre es obligatorio y único en el realm. [Suposición] Vacío, en blanco o repetido → rechazo con mensaje, nada creado | `org.adoc:41`; obligatorio: formulario de la Admin Console |
| FR-03 | Alias: único; si falta, se usa el nombre (y falla si el nombre tiene caracteres prohibidos); sin espacio ASCII, control ni `\`; `*` solo reservado; `*` interno, `/`, `:` y Unicode admitidos; no se puede cambiar | `org.adoc:44` |
| FR-04 | Un dominio no puede pertenecer a dos organizaciones | `org.adoc:50`, `dom.adoc:99` |
| FR-05 | Los dominios se guardan y comparan en minúsculas | `dom.adoc:100` |
| FR-06 | `*.` una sola vez y al inicio; un comodín necesita ≥ 2 partes base; un dominio tiene ≤ 10 partes | `dom.adoc:101-103` |
| FR-07 | Un usuario existente puede agregarse como miembro no gestionado y sigue pudiendo autenticarse. [Suposición] No se agrega dos veces ni un inexistente | `mem.adoc:46-49,67-80` |
| FR-08 | Quitar a un miembro: no gestionado → la cuenta se conserva; gestionado → la cuenta se elimina | `mem.adoc:44,48` |
| FR-09 | El tipo de membresía se cambia a `MANAGED`/`UNMANAGED`. [Suposición] Otro valor se rechaza | `mem.adoc:55-62` |
| FR-10 | Invitar por correo envía **un** correo con enlace y deja la invitación `Pending`; a un usuario existente también le envía el correo, sin hacerlo miembro. [Suposición] Un correo inválido se rechaza sin enviar nada | `mem.adoc:85-104,127-135` |
| FR-11 | Reenviar envía otro correo; eliminar quita la invitación. [Suposición] Su enlace ya no sirve | `mem.adoc:150-168` |
| FR-12 | Al aceptar sin cuenta, el registro exige el mismo correo; la persona queda miembro y la invitación se elimina | `mem.adoc:104-109,177` |
| FR-13 | Deshabilitada: sigue gestionable; gestionados no entran, no gestionados sí; al rehabilitar, vuelven a entrar. [Suposición] No puede invitar | `org.adoc:65-73` |
| FR-14 | Eliminarla borra la organización y sus miembros gestionados; los no gestionados permanecen | `org.adoc:76-86` |

---

## 4. Diseño de las pruebas

Detalle completo: `evidence/diseno-casos-REQ-03.md`. Ahí están los 57 casos con ID, funcionalidad, requisitos, técnica, entradas y resultado esperado, y los modelos de estados y de decisión.

| Técnica | Casos |
|---|---|
| Partición de equivalencia | Nombres T01–T05; alias T06–T14 (4 clases inválidas, 3 válidas); dominios T16–T22; correos T33, T34, T34b |
| Valores límite | Partes de un dominio: 1/2 base del comodín (T20/T19); 10/11 partes exacto (T23/T24) y con comodín (T24b/T24c) |
| Transición de estados | Membresía: SIN → UNMANAGED ↔ MANAGED → quitado/eliminado, con 3 transiciones inválidas (T25–T32); deshabilitada → habilitada (T43) |
| Tabla de decisión | Habilitada × tipo → ¿se autentica? (R1–R4: T38–T41); tipo → ¿sobrevive la cuenta al borrar la organización? (T46, T47) |
| Escenarios por UI | U1, U2, U5, U6 (curso principal y de excepción) y **dos escenarios encadenados**: **U3** (F4 → F3) y **U4** (F3 → F5 → F6) |

**Escenario encadenado A, U3** (invitar → registrarse → ser miembro):
1. El admin, en la Admin Console, invita un correo.
2. Ve la notificación de enviado y la invitación `Pending`.
3. Mailpit recibe **1** correo.
4. La persona sigue el enlace; el formulario de registro propone el correo invitado; se registra y termina en la consola de cuenta.
5. El admin la ve en *Members*, y la invitación ya no está.

**Escenario encadenado B, U4** (miembro → deshabilitar → eliminar):
1. El admin agrega un usuario del realm con "Add realm user", y el usuario pasa a gestionado.
2. La persona **entra**.
3. El admin deshabilita la organización con el interruptor: la persona **no entra** y ve "Account is disabled…".
4. El admin la elimina desde el menú de acciones: la cuenta **ya no existe** y la persona no entra.

Cursos de excepción por UI:
- U2: nombre duplicado → notificación de error.
- U5: enlace de una invitación eliminada → sin formulario de registro.
- U6: registrarse con otro correo → error, nada creado.

---

## 5. Implementación y ejecución

Detalle: `evidence/despliegue-REQ-01.md` y `evidence/implementacion-REQ-04-a-REQ-06.md`.

**Herramientas.**
- Docker Compose.
- Keycloak `999.0.0-SNAPSHOT` + PostgreSQL 17.6 + Mailpit 1.33.1.
- Python 3.12, pytest 8.3.4, requests 2.32.3 y **Selenium 4.27.1** con Chromium 156 *headless*.
- El runner va en un contenedor `system-tests` del mismo Compose: solo hace falta Docker Desktop.

**Comandos.**

```bash
cd delivery3
docker compose up -d --wait               # desplegar el sistema: un solo comando (≈ 31 s)
bash scripts/run-system-tests.sh          # correr la suite → results/<fecha>/  (exit 0 / 1 FAIL / 3 INCONCLUSO)
docker compose down -v                    # al terminar
```

Equivalente directo: `docker compose --profile tests run --rm system-tests -v -rs`.

**Control de los datos de prueba.**
- **Realm base versionado**, `deploy/realm/team-f-realm.json`, importado al arrancar: SMTP hacia Mailpit, registro habilitado, cliente `sq-login`, 0 organizaciones y 0 usuarios.
- **Volumen propio** que `down -v` borra.
- **Datos únicos por test**: nombres, dominios y correos con un sufijo aleatorio. Ningún test depende de otro ni del orden.
- **Oráculos filtrados** por esa identidad única: Mailpit por destinatario, organizaciones por nombre exacto.
- **Conteos relativos** (antes/después) para "nada se creó".

**UI: Page Object y esperas.** `system-tests/pages.py` concentra los `data-testid`, los XPath y las esperas. Los tests solo hablan de organizaciones, miembros e invitaciones.
Cada espera es una condición observable (visibilidad, *staleness* de la página anterior, estado del interruptor, ruta de la URL), nunca un tiempo fijo. E2.2 mide la diferencia.

**Etiquetas e inconclusos.**
- Cada test lleva `@pytest.mark.fr("FR-xx", …)`.
- Si el punto de entrada o el buzón no responden, el criterio de entrada marca **todos** los tests como **INCONCLUSO** (no FAIL), y el runner sale con exit 3.
- Evidencia: E1.1, 57 INCONCLUSO, y la primera corrida tras un despliegue limpio, que mostró un problema real de preparación del entorno (§7.3).

**Resultado de la corrida de referencia** (`results/20261207-191148-referencia/trazabilidad.txt`):

```
FR-01   3 tests  3 passed               FR-08   2 tests  2 passed
FR-02   4 tests  4 passed               FR-09   4 tests  4 passed
FR-03  11 tests  11 passed              FR-10   6 tests  6 passed
FR-04   2 tests  2 passed               FR-11   3 tests  3 passed
FR-05   3 tests  3 passed               FR-12   2 tests  2 passed
FR-06   8 tests  7 passed, 1 failed   failed: T24
FR-07   5 tests  5 passed               FR-13   8 tests  8 passed
                                        FR-14   5 tests  5 passed
======================== 1 failed, 56 passed in 33.23s =========================
```

Repetible: 4 corridas completas (`…-185946`, `…-190731`, `…-190803`, `…-191148-referencia`) dieron veredictos idénticos.

**Experimentos "romper a propósito"** (`evidence/experimentos-REQ-07.md`):

| Exp. | Qué se rompió | Qué se observó |
|---|---|---|
| E1.1 | Keycloak detenido | 57 INCONCLUSO, 0 FAIL |
| E1.2 | **Versión nueva** con un defecto: una clase recompilada, `parts < 2` → `parts <= 2` | **Solo T19** (valor límite) pasa a FAIL; la UI no lo ve |
| E1.3 | URL pública "de producción" (`frontendUrl`) | Solo la UI falla (U3–U6): el entorno de pruebas difiere del de producción |
| E2.1 | `account-console` sin *redirect URIs* | Solo la UI falla (U3, U4); los 51 casos de API no cambian |
| E2.2 | Sin esperas / con `sleep(1)` | Sin esperas: falla de forma **no determinista** (U3; U3; U3 + U4). Con sleep: pasa, pero un 50 % más lento |
| E2.3 | Vigencia de invitaciones de 12 h → 10 min | **Nada** cambia: ningún FR la fija |

**Sesión exploratoria** (`evidence/exploratoria-REQ-08.md`): 18 observaciones; de ellas salen H-2 y la mayoría de los problemas de §7.2.

---

## 6. Adecuación

Detalle: `evidence/adecuacion-REQ-10.md`.

| FR | Casos | Veredictos |
|---|---|---|
| FR-01 | T01, T02, U1 | 3 PASS |
| FR-02 | T03, T04, T05, U2 | 4 PASS |
| FR-03 | T01, T06–T15 | 11 PASS |
| FR-04 | T16, T17 | 2 PASS |
| FR-05 | T17, T18, U1 | 3 PASS |
| FR-06 | T19–T24, T24b, T24c | 7 PASS, **1 FAIL (T24)** |
| FR-07 | T25, T26, T27, U3, U4 | 5 PASS |
| FR-08 | T28, T31 | 2 PASS |
| FR-09 | T29–T32 | 4 PASS |
| FR-10 | T33, T34, T34b, T37, T44, U3 | 6 PASS |
| FR-11 | T35, T36, U5 | 3 PASS |
| FR-12 | U3, U6 | 2 PASS |
| FR-13 | T38–T44, U4 | 8 PASS |
| FR-14 | T45–T48, U4 | 5 PASS |

**14/14 FR tienen casos; 13 sin fallas y FR-06 con un defecto (H-1).** Pero la cobertura mide extensión, no fuerza: FR-03 tiene 11 casos y FR-12 solo 2.

**Lo que queda sin verificar:**
- **FR-12**: la aceptación por un **usuario existente** y por **IdP**. Es el punto más débil, en la funcionalidad de mayor riesgo.
- **FR-02 y FR-04**: la unicidad al **editar**, y la de dominios bajo concurrencia.
- **FR-08**: quitar por la UI.
- **FR-10 y FR-11**: el estado *Expired* y la nueva vigencia al reenviar.
- **FR-13 y FR-14**: lo relativo a IdP y a *tokens*.
- **FR-06**: el caso ambiguo del comodín de 10 partes contando el `*`.

**Lo que ningún FR dice** tampoco se verifica: longitudes máximas, mayúsculas, espacios, vigencia, invitación duplicada. Eso lo encontró la exploración, no la suite.

**Cada nivel ve defectos distintos** (E1.2 frente a E2.1/E1.3): la API da la amplitud; la UI, el recorrido de la persona.

---

## 7. Hallazgos

### 7.1 Defectos

| ID | Requisito | Pasos para reproducir | Esperado | Observado |
|---|---|---|---|---|
| **H-1** | FR-06 (c) "A domain cannot have more than 10 parts" (`dom.adoc:102`) | `POST /admin/realms/team-f/organizations` con `{"name":"x","domains":[{"name":"p0.p1.p2.p3.p4.p5.p6.p7.p8.d1.test"}]}` (11 partes). Test **T24** | Rechazo, como con el mismo dominio con comodín: `*.p0.….test` → 400 `Domain has too many parts (max 10 allowed)` (T24c) | **201**: la organización se crea con un dominio de 11 partes. Diagnóstico (fuera del veredicto): `Organizations.java:365-373` aplica el límite **solo** dentro de la rama del comodín |
| **H-2** | FR-02 (un nombre inválido se rechaza con un mensaje) / PR-3 | Crear una organización con un nombre de **256** caracteres, por la API o por la Admin Console (sonda X05) | Un rechazo que explique el límite (255 se acepta, X04) | **500** `"For more on this error consult the server log."` El límite existe solo en la base de datos (`VARCHAR(255)`, H-1 de D2). A nivel de sistema, el administrador ve un error genérico que no le dice qué corregir |

Ambos se reproducen en cada corrida: T24 en las 4 corridas completas; X05 en las dos sesiones exploratorias.
H-2 no tiene un caso en la suite, porque ningún requisito fija el límite. Es la recomendación n.º 1 de §6.

### 7.2 Problemas en los requisitos

| # | Problema | Consecuencia |
|---|---|---|
| PR-1 | No se especifica qué responde el sistema al violar una regla (código, forma del mensaje) | Oráculo tolerante: 400 o 409 + mensaje + nada creado |
| PR-2 | "≤ 10 partes" no aclara si el `*` cuenta | Casos con comodín elegidos lejos del límite ambiguo (T24b, T24c) |
| PR-3 | Ninguna longitud máxima documentada | Se materializó como H-2 |
| PR-4 | No se dice si nombre y alias distinguen mayúsculas | `Acme` y `acme` son dos organizaciones (X02, X06) |
| PR-5 | No se documenta el tipo de membresía de quien acepta por **registro** | En D2 resultó `MANAGED` (H-9 de D2): borrar la organización borra esas cuentas |
| PR-6 | La documentación cita la ruta inexistente `/admin/realms/{realm}/orgs/{orgId}/invitations` | Se usa `/organizations/{id}/invitations` |
| PR-7 | "Usa el flujo de autorregistro del realm", pero no dice qué pasa si el registro está deshabilitado | La invitación permite registrarse igual (X17) |
| PR-8 | Sin regla para espacios iniciales/finales, dominios de 1 parte, IDN, invitación duplicada o a un miembro | X03, X08, X10, X14, X15: comportamientos razonables o dudosos, todos sin especificar |
| PR-9 | La vigencia de las invitaciones no está en ningún requisito | De 12 h a 10 min, ningún test lo nota (E2.3) |

### 7.3 Observaciones del entorno y de la verificación

- **Preparación del entorno.** Keycloak declara `/health/ready = UP` **antes** de importar el realm de datos de prueba.
  Con ese *healthcheck*, `docker compose up --wait` devolvió el control y la primera corrida fue 57 INCONCLUSO (`results/20261207-191047-arranque-inconcluso/`).
  Se corrigió: "listo" = `GET /realms/team-f` → 200.
- **El criterio de entrada solo mira la API.** Con una URL pública que el runner no alcanza (E1.3), los escenarios de UI dieron FAIL, cuando en realidad el problema es del entorno.
  Mejora: que el criterio de entrada siga también un enlace del realm.
- **Revelación del estado de la cuenta** (X18). El login de un miembro gestionado de una organización deshabilitada muestra "Account is disabled" **antes** de pedir la contraseña.
  Es un tema de seguridad, fuera del alcance de esta entrega (PDF §2), y se deja registrado.
- **Intermitencia del propio Page Object.** El modal "Add realm user" re-renderiza la tabla tras la búsqueda: falló 1 vez en 4.
  Se corrigió esperando una condición (la búsqueda aplicada) y volviendo a localizar el elemento en cada intento. Fue un defecto **del test**, no del sistema.
