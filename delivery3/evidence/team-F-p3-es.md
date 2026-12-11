# Entrega 3: Verificación funcional a nivel de sistema

**Software Quality 2026-II · Equipo F · Sistema bajo prueba: Keycloak (feature *Organizations*), desplegado y tratado como caja negra**

Todas las cifras y todos los veredictos de este documento salen de ejecuciones reales. Cada ejecución deja su evidencia (salida de pytest, veredictos, matriz de trazabilidad y capturas de pantalla) en una carpeta del repositorio del equipo, enlazada donde hace falta.

**Corrida de referencia** (7-dic-2026, 19:11), [evidencia](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-3/delivery3/results/20261207-191148-referencia):
- despliegue limpio, desde cero (`docker compose down -v` → `docker compose up -d --wait`): 31 s;
- suite completa: 57 tests, **56 PASS, 1 FAIL**, 33,2 s.

Referencia metodológica: *Laboratory 3 — Functional System-Level Verification*.

**Convenciones de este documento**

| Código | Significa |
|---|---|
| F1–F6 | Funcionalidades elegidas (§3.1) |
| FR-01–FR-14 | Requisitos funcionales (§3.2) |
| T01–T48 | Casos de prueba por la API (Anexo A) |
| U1–U6 | Escenarios por la interfaz de usuario (Anexo A) |
| E1.1–E2.3 | Experimentos "romper a propósito" (§5) |
| X01–X18 | Observaciones de la sesión exploratoria (Anexo B) |
| H-1, H-2 | Defectos encontrados (§7.1) |
| PR-1–PR-9 | Problemas en los requisitos (§7.2) |

---

## 1. Equipo

**Equipo F.**
Integrantes: **Jeyson Steven Amado Aguillon, Sergio Arévalo, Juan David Carranza Sánchez, Luis Hernán Gómez Banoy, Diana Fernanda Reyes Marciales, Andrés Mauricio Velandia Moya** 

---

## 2. Sistema de software

**Keycloak** es un servidor de gestión de identidad y acceso de código abierto: inicio de sesión único, OIDC/SAML, federación de usuarios, *identity brokering* y consola de administración.
La feature **Organizations** modela organizaciones dentro de un realm: miembros gestionados y no gestionados, dominios de correo, invitaciones por correo y vínculos con proveedores de identidad.
Es la misma feature de las entregas 1 (componente) y 2 (integración). Ahora se verifica el **sistema completo desplegado**, por sus puntos de entrada.

| Dato | Valor |
|---|---|
| Repositorio | https://github.com/keycloak/keycloak, rama `main` |
| Versión bajo prueba | commit [`d22c7c587818ecf3517c349e9efa199b24623bbe`](https://github.com/keycloak/keycloak/tree/d22c7c587818ecf3517c349e9efa199b24623bbe), `999.0.0-SNAPSHOT`. Es la misma copia de las entregas 1 y 2 |
| Imagen desplegada | `team-f/keycloak:999.0.0-SNAPSHOT-d22c7c58` (id `sha256:737499e3…`). El equipo la construyó en la Entrega 2 a partir del código fuente de ese mismo commit, y aquí se reutiliza sin cambios: las tres entregas prueban exactamente la misma versión |
| Repositorio del equipo | https://github.com/amvm6837/team-f-sq-2026, rama `entregable-3`, carpeta `delivery3/` |

**Frontera del sistema**:
- **Punto de entrada único**: Keycloak en `:8080` (host `localhost:18080`). Por ahí pasan la UI (Admin Console, login, registro y cuenta del realm) y la API (Admin REST).
- **Punto de observación**: Mailpit, que sustituye al servidor SMTP externo. Un correo enviado es una salida del sistema, como el *journal* de WireMock del laboratorio.
- **Interno**: PostgreSQL. Los tests nunca lo leen: el veredicto depende solo de lo observable.

---

## 3. Funcionalidades y requisitos

### 3.1 Funcionalidades elegidas por riesgo

| ID | Funcionalidad | Riesgo | Justificación |
|---|---|---|---|
| F1 | Crear una organización | Alto | Muchas reglas de entrada (nombre, alias). En la Entrega 2, un nombre o un alias de 256 caracteres produjo un error 500 en vez de un rechazo |
| F2 | Gestionar dominios | Alto | El dominio decide la organización de un correo y el enrutamiento del login |
| F3 | Gestionar miembros | Alto | Quitar un miembro **gestionado borra la cuenta** |
| F4 | Invitar miembros por correo | **Muy alto** | Encadena tres partes (API, correo y navegador). En la Entrega 2 tuvo dos defectos de integración: un correo de invitación enviado sin que la invitación quedara guardada, y una membresía de tipo distinto al documentado al aceptar registrándose |
| F5 | Habilitar / deshabilitar | Alto | Es control de acceso: quién puede entrar |
| F6 | Eliminar una organización | Alto | Borrado irreversible de cuentas gestionadas |

**Funcionalidades no elegidas (riesgo residual).** El enunciado pide al menos cinco funcionalidades; se eligieron seis. Se priorizaron las de mayor impacto si fallan: control de acceso, borrado irreversible de cuentas, y funcionalidades que ya tuvieron defectos en la Entrega 2. Las demás funcionalidades de *Organizations* quedan fuera por estas razones:

| Funcionalidad | Por qué no se eligió |
|---|---|
| Vincular proveedores de identidad (IdP) y enrutar el login por dominio | Exige desplegar un segundo proveedor de identidad, lo que agranda mucho el entorno. Ya se verificó en la Entrega 2, a nivel de integración. Además, buena parte de su riesgo está en el flujo de autenticación federada, más cerca de la seguridad, que el enunciado deja fuera del alcance (§2) |
| Grupos de organización | Ordenan a los miembros en equipos o departamentos. Un fallo no deja a nadie sin acceso ni borra cuentas: su impacto es menor que el de F3, F5 y F6 |
| Atributos | Pares clave/valor de metadatos. La documentación tiene muy pocas reglas que se puedan verificar, y su impacto es bajo |
| *Claims* de la organización en los *tokens* | Verificarlos exige obtener y decodificar un *token* con un cliente OIDC. Dependen de los atributos, y su impacto recae en las aplicaciones que consumen el *token*, no en la gestión de organizaciones |

### 3.2 Requisitos funcionales

**Fuentes.** La documentación oficial de Keycloak en el commit bajo prueba ([carpeta *organizations*](https://github.com/keycloak/keycloak/tree/d22c7c587818ecf3517c349e9efa199b24623bbe/docs/documentation/server_admin/topics/organizations)). Las citas tienen la forma `archivo:líneas`, con estas abreviaturas: `org.adoc` = `managing-organization.adoc`, `dom.adoc` = `managing-domains.adoc` y `mem.adoc` = `managing-members.adoc`.

**Qué es una [Suposición].** Es la parte de un requisito que la documentación **no dice** y que el equipo tuvo que completar para poder fijar un resultado esperado. No es el comportamiento observado ni el deseado: es lo que el equipo consideró correcto, y se fijó **antes** de ejecutar las pruebas. Si el sistema se comporta distinto, el test queda en FAIL o la diferencia se reporta como problema del requisito (§7.2); el esperado no se ajusta a lo observado. La última columna dice de dónde sale cada suposición. Un guion (—) en esa columna significa que la documentación dice todo lo necesario para ese requisito: el resultado esperado de sus casos sale entero de la fuente citada y no hizo falta suponer nada (FR-03 a FR-06, FR-08, FR-12 y FR-14).

| FR | Requisito (documentado) | Fuente | [Suposición] y de dónde sale |
|---|---|---|---|
| FR-01 | Crear una organización con nombre y, opcionalmente, alias, dominios y descripción; queda listada con esos datos | `org.adoc:34-52` | Queda **habilitada** al crearse. Sale de la Admin Console, que muestra el interruptor *Enabled* encendido |
| FR-02 | El nombre es único en el realm | `org.adoc:41` | El nombre es **obligatorio** (el formulario de la Admin Console lo exige). Un nombre vacío, en blanco o repetido se **rechaza con un mensaje y no se crea nada**: la documentación no dice qué pasa al violar la regla |
| FR-03 | Alias: único; si falta, se usa el nombre (y falla si el nombre tiene caracteres prohibidos); sin espacio ASCII, caracteres de control ni `\`; `*` solo está reservado; se admiten `*` interno, `/`, `:` y Unicode; no se puede cambiar | `org.adoc:44` | — |
| FR-04 | Un dominio no puede pertenecer a dos organizaciones | `org.adoc:50`, `dom.adoc:99` | — |
| FR-05 | Los dominios se guardan y comparan en minúsculas | `dom.adoc:100` | — |
| FR-06 | `*.` una sola vez y al inicio; un comodín necesita ≥ 2 partes base; un dominio tiene ≤ 10 partes | `dom.adoc:101-103` | — |
| FR-07 | Un usuario existente puede agregarse como miembro no gestionado y sigue pudiendo autenticarse | `mem.adoc:46-49,67-80` | **No** se puede agregar dos veces al mismo usuario ni agregar uno que no existe. La documentación no trata estos casos |
| FR-08 | Quitar a un miembro: si es no gestionado, la cuenta se conserva; si es gestionado, la cuenta se elimina | `mem.adoc:44,48` | — |
| FR-09 | El tipo de membresía se cambia a `MANAGED` o `UNMANAGED` | `mem.adoc:55-62` | Cualquier **otro valor se rechaza** y el tipo no cambia. La documentación solo define esos dos tipos |
| FR-10 | Invitar por correo envía **un** correo con enlace y deja la invitación `Pending`; a un usuario existente también le envía el correo, sin hacerlo miembro | `mem.adoc:85-104,127-135` | Un correo **vacío o mal formado se rechaza** y no se envía nada. La documentación no trata entradas inválidas |
| FR-11 | Reenviar una invitación envía otro correo; eliminarla la quita de la lista | `mem.adoc:150-168` | Después de eliminarla, **su enlace ya no sirve** para registrarse. Se deduce de que la documentación dice que eliminarla la quita "de forma permanente" |
| FR-12 | Al aceptar sin tener cuenta, el registro exige el mismo correo invitado; la persona queda como miembro y la invitación se elimina | `mem.adoc:104-109,177` | — |
| FR-13 | Una organización deshabilitada sigue siendo gestionable; sus miembros gestionados no pueden autenticarse y los no gestionados sí; al rehabilitarla, los gestionados vuelven a entrar (esto último se deduce de la misma regla) | `org.adoc:65-73` | Una organización deshabilitada **no puede invitar**. Sale del mensaje de error "Organization is disabled" que el sistema tiene previsto para las invitaciones |
| FR-14 | Eliminar una organización la borra junto con sus miembros gestionados; los no gestionados permanecen | `org.adoc:76-86` | — |

---

## 4. Diseño de las pruebas

La tabla completa de los 57 casos (ID, funcionalidad, requisitos, técnica, curso, entradas y resultado esperado) y los modelos de estados y de decisión están en el **Anexo A**.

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

**Escenario encadenado adicional (propuesto, no implementado).** El enunciado pide dos escenarios encadenados, y U3 y U4 los cubren. Ninguno de los dos pasa por F1 ni F2. Si hubiera tiempo, el siguiente sería **C** (F1 → F2 → F4 → F3), por la UI:
1. El admin crea una organización con el dominio `acme-….test` (F1, F2).
2. Intenta crear otra con el mismo dominio y ve un error (FR-04).
3. Invita a `persona@acme-….test` (F4); Mailpit recibe 1 correo.
4. La persona se registra desde el enlace y aparece como miembro (FR-12, F3).
5. El admin la quita de la organización y comprueba qué pasa con la cuenta (FR-08). Este paso dependería de PR-5 (§7.2).

---

## 5. Implementación y ejecución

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
- **Realm base versionado** en el repositorio ([archivo JSON](https://github.com/amvm6837/team-f-sq-2026/blob/entregable-3/delivery3/deploy/realm/team-f-realm.json)) e importado al arrancar: SMTP hacia Mailpit, registro habilitado, cliente `sq-login`, 0 organizaciones y 0 usuarios.
- **Volumen propio** que `down -v` borra.
- **Datos únicos por test**: nombres, dominios y correos con un sufijo aleatorio. Ningún test depende de otro ni del orden.
- **Oráculos filtrados** por esa identidad única: Mailpit por destinatario, organizaciones por nombre exacto.
- **Conteos relativos** (antes/después) para "nada se creó".

**UI: Page Object y esperas.** Un solo módulo, [`pages.py`](https://github.com/amvm6837/team-f-sq-2026/blob/entregable-3/delivery3/system-tests/pages.py), concentra los `data-testid`, los XPath y las esperas. Los tests solo hablan de organizaciones, miembros e invitaciones.
Cada espera es una condición observable (visibilidad, *staleness* de la página anterior, estado del interruptor, ruta de la URL), nunca un tiempo fijo. El experimento E2.2 (más abajo) mide la diferencia.

**Etiquetas e inconclusos.**
- Cada test lleva `@pytest.mark.fr("FR-xx", …)`.
- Si el punto de entrada o el buzón no responden, el criterio de entrada marca **todos** los tests como **INCONCLUSO** (no FAIL), y el runner sale con exit 3.
- Evidencia: el experimento E1.1 (Keycloak detenido) dio 57 INCONCLUSO; y la primera corrida tras un despliegue limpio también dio INCONCLUSO, lo que destapó un problema real de preparación del entorno (§7.3).

**Resultado de la corrida de referencia** (matriz de trazabilidad que el runner genera al terminar):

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

Repetible: 4 corridas completas, el 7-dic-2026 a las 18:59, 19:07, 19:08 y 19:11, dieron veredictos idénticos ([todas las corridas](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-3/delivery3/results)).

**Experimentos "romper a propósito".** Como en el laboratorio, se rompió a propósito el sistema o el entorno para comprobar que la suite detecta lo que debe, y en qué nivel (API o UI). Cada experimento se aplicó, se corrió la suite y se revirtió; tras revertir, la suite volvió a dar los veredictos de la referencia.

| Exp. | Qué se rompió | Qué se observó |
|---|---|---|
| E1.1 | Keycloak detenido | 57 INCONCLUSO, 0 FAIL |
| E1.2 | **Versión nueva** con un defecto: una clase recompilada, `parts < 2` → `parts <= 2` | **Solo T19** (valor límite) pasa a FAIL; la UI no lo ve |
| E1.3 | URL pública "de producción" (`frontendUrl`) | Solo la UI falla (U3–U6): el entorno de pruebas difiere del de producción |
| E2.1 | `account-console` sin *redirect URIs* | Solo la UI falla (U3, U4); los 51 casos de API no cambian |
| E2.2 | Sin esperas / con `sleep(1)` | Sin esperas: falla de forma **no determinista** (U3; U3; U3 + U4). Con sleep: pasa, pero un 50 % más lento |
| E2.3 | Vigencia de invitaciones de 12 h → 10 min | **Nada** cambia: ningún FR la fija |

**Sesión exploratoria.** Con el *charter* "crear organizaciones con nombres, alias y dominios inusuales, e invitaciones con correos inusuales", se hicieron 18 sondas reproducibles (X01–X18, Anexo B). De ellas salen H-2 y la mayoría de los problemas de §7.2.

---

## 6. Adecuación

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

**Cada nivel ve defectos distintos** (E1.2 frente a E2.1 y E1.3): la API da la amplitud; la UI, el recorrido de la persona.

**Mejoras propuestas** (en orden):
1. U7: aceptar una invitación siendo un usuario existente (FR-12, el requisito más débil).
2. La unicidad al editar (FR-02, FR-04).
3. Convertir X05 (longitud máxima, H-2), X14 y X15 (invitación duplicada o a un miembro) en requisitos y casos.
4. El escenario encadenado C (§4), que llevaría F1 y F2 a una cadena.

---

## 7. Hallazgos

### 7.1 Defectos

| ID | Requisito | Pasos para reproducir | Esperado | Observado |
|---|---|---|---|---|
| **H-1** | FR-06 (c) "A domain cannot have more than 10 parts" (`dom.adoc:102`) | `POST /admin/realms/team-f/organizations` con `{"name":"x","domains":[{"name":"p0.p1.p2.p3.p4.p5.p6.p7.p8.d1.test"}]}` (11 partes). Test **T24** | Rechazo, como con el mismo dominio con comodín: `*.p0.….test` → 400 `Domain has too many parts (max 10 allowed)` (T24c) | **201**: la organización se crea con un dominio de 11 partes. Diagnóstico (fuera del veredicto): `Organizations.java:365-373` aplica el límite **solo** dentro de la rama del comodín |
| **H-2** | FR-02 (un nombre inválido se rechaza con un mensaje) / PR-3 | Crear una organización con un nombre de **256** caracteres, por la API o por la Admin Console (sonda X05) | Un rechazo que explique el límite (255 se acepta, X04) | **500** `"For more on this error consult the server log."` El límite existe solo en la base de datos (una columna de 255 caracteres; ya se había visto en la Entrega 2). A nivel de sistema, el administrador ve un error genérico que no le dice qué corregir |

Ambos se reproducen: T24 falla en las 4 corridas completas; X05 se observó en la sesión exploratoria.
H-2 no tiene un caso en la suite, porque ningún requisito fija el límite. Es la mejora n.º 3 de §6.

### 7.2 Problemas en los requisitos

| # | Problema | Consecuencia |
|---|---|---|
| PR-1 | No se especifica qué responde el sistema al violar una regla (código, forma del mensaje) | Oráculo tolerante: 400 o 409 + mensaje + nada creado |
| PR-2 | "≤ 10 partes" no aclara si el `*` cuenta | Casos con comodín elegidos lejos del límite ambiguo (T24b, T24c) |
| PR-3 | Ninguna longitud máxima documentada | Se materializó como H-2 |
| PR-4 | No se dice si nombre y alias distinguen mayúsculas | `Acme` y `acme` son dos organizaciones (X02, X06) |
| PR-5 | No se documenta el tipo de membresía de quien acepta por **registro** | En la Entrega 2 se observó que quien acepta registrándose queda como miembro **gestionado** (`MANAGED`): al borrar la organización, esas cuentas se borran también |
| PR-6 | La documentación cita la ruta inexistente `/admin/realms/{realm}/orgs/{orgId}/invitations` | Se usa `/organizations/{id}/invitations` |
| PR-7 | "Usa el flujo de autorregistro del realm", pero no dice qué pasa si el registro está deshabilitado | La invitación permite registrarse igual (X17) |
| PR-8 | Sin regla para espacios iniciales/finales, dominios de 1 parte, IDN, invitación duplicada o a un miembro | X03, X08, X10, X14, X15: comportamientos razonables o dudosos, todos sin especificar |
| PR-9 | La vigencia de las invitaciones no está en ningún requisito | De 12 h a 10 min, ningún test lo nota (E2.3) |

### 7.3 Observaciones del entorno y de la verificación

- **Preparación del entorno.** Keycloak declara `/health/ready = UP` **antes** de importar el realm de datos de prueba.
  Con ese *healthcheck*, `docker compose up --wait` devolvió el control y la primera corrida fue 57 INCONCLUSO ([evidencia](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-3/delivery3/results/20261207-191047-arranque-inconcluso)).
  Se corrigió: "listo" = `GET /realms/team-f` → 200.
- **El criterio de entrada solo mira la API.** Con una URL pública que el runner no alcanza (E1.3), los escenarios de UI dieron FAIL, cuando en realidad el problema es del entorno.
  Mejora: que el criterio de entrada siga también un enlace del realm.
- **Revelación del estado de la cuenta** (X18). El login de un miembro gestionado de una organización deshabilitada muestra "Account is disabled" **antes** de pedir la contraseña.
  Es un tema de seguridad, fuera del alcance de esta entrega (§2 del enunciado), y se deja registrado.
- **Intermitencia del propio Page Object.** El modal "Add realm user" re-renderiza la tabla tras la búsqueda: falló 1 vez en 4.
  Se corrigió esperando una condición (la búsqueda aplicada) y volviendo a localizar el elemento en cada intento. Fue un defecto **del test**, no del sistema.

---

## Anexo A. Casos de prueba

Los casos se derivan de los requisitos del §3.2, **no** del comportamiento observado.
Técnicas: **PE** = partición de equivalencia, **VL** = valores límite, **TE** = transición de estados, **TD** = tabla de decisión, **ESC** = escenario. Cursos: **P** = principal, **E** = excepción.
"Rechazo" = respuesta 400 o 409 **con** mensaje de error, y el número de organizaciones no cambia (PR-1). Cada test crea sus propios datos con un sufijo único (`-<8 hex>`), que en las entradas aparece como `…`.

### A.1 Modelos de las técnicas

**Transición de estados de la membresía (FR-07 a FR-09):**

```
                 agregar (T25)                  PUT MANAGED (T29)
 SIN_MEMBRESÍA ───────────────▶ UNMANAGED ─────────────────────▶ MANAGED
       ▲                          │  ▲      PUT UNMANAGED (T30)     │
       │      quitar (T28)        │  └──────────────────────────────┘
       └──────────────────────────┘                                 │ quitar (T31)
   (la cuenta sigue en el realm)                                    ▼
                                                     CUENTA ELIMINADA DEL REALM
 Transiciones inválidas: agregar estando ya en UNMANAGED (T26), agregar un usuario inexistente (T27),
 PUT con un tipo que no existe (T32).
```

**Tabla de decisión de la autenticación (FR-13):**

| Regla | Organización habilitada | Tipo de membresía | ¿Puede autenticarse? | Caso |
|---|---|---|---|---|
| R1 | Sí | UNMANAGED | Sí | T38 |
| R2 | Sí | MANAGED | Sí | T39 |
| R3 | No | UNMANAGED | Sí (`org.adoc:71`) | T40 |
| R4 | No | MANAGED | **No** (`org.adoc:69`) | T41, U4 |

**Tabla de decisión de la eliminación (FR-14):** UNMANAGED → la cuenta permanece y puede autenticarse (T46); MANAGED → la cuenta se elimina (T47, U4).

### A.2 Tabla de casos

| ID | Func. | FR | Técnica | Curso | Entradas | Resultado esperado |
|---|---|---|---|---|---|---|
| T01 | F1 | FR-01, FR-03 | PE (válida) | P | nombre `acme-…`, sin alias | 201; listada; `alias` = nombre; `enabled=true` |
| T02 | F1 | FR-01 | PE (válida) | P | nombre `Acme Corp-…`, alias `acme-…`, dominio único, descripción | 201; los 4 campos se guardan tal cual |
| T03 | F1 | FR-02 | PE (inválida) | E | nombre `""` | Rechazo; nada creado |
| T04 | F1 | FR-02 | PE (inválida) | E | nombre `"   "` | Rechazo; nada creado |
| T05 | F1 | FR-02 | PE (inválida) | E | un nombre ya existente, con otro alias | Rechazo; sigue habiendo 1 con ese nombre |
| T06 | F1 | FR-03 | PE (inválida) | E | alias `acme corp-…` (espacio ASCII) | Rechazo |
| T07 | F1 | FR-03 | PE (inválida) | E | alias `acme\corp-…` | Rechazo |
| T08 | F1 | FR-03 | PE (inválida) | E | alias `acme<TAB>corp-…` (carácter de control) | Rechazo |
| T09 | F1 | FR-03 | PE (inválida) | E | alias `*` | Rechazo (reservado) |
| T10 | F1 | FR-03 | PE (válida) | P | alias `acme*corp-…` | 201; alias guardado |
| T11 | F1 | FR-03 | PE (válida) | P | alias `acme/corp:eu-…` | 201; alias guardado |
| T12 | F1 | FR-03 | PE (válida) | P | alias `ácme-ñandú-…` | 201; alias guardado |
| T13 | F1 | FR-03 | PE (inválida) | E | nombre `Acme Corp-…` **sin** alias | Rechazo (el nombre no sirve como alias) |
| T14 | F1 | FR-03 | PE (inválida) | E | alias ya usado por otra organización | Rechazo |
| T15 | F1 | FR-03 | PE (inválida) | E | `PUT` con un alias distinto | Rechazo; el alias no cambia |
| T16 | F2 | FR-04 | PE (inválida) | E | 2.ª organización con el dominio de la 1.ª | Rechazo; la 2.ª no existe |
| T17 | F2 | FR-04, FR-05 | PE (inválida) | E | el mismo dominio en MAYÚSCULAS | Rechazo (es el mismo dominio) |
| T18 | F2 | FR-05 | PE (válida) | P | dominio `Acme-….Example.TEST` | 201; guardado en minúsculas |
| T19 | F2 | FR-06 | VL (2 partes base) | P | `*.d….test` | 201 |
| T20 | F2 | FR-06 | VL (1 parte base) | E | `*.test` | Rechazo |
| T21 | F2 | FR-06 | PE (inválida) | E | `sub.*.d….test` | Rechazo |
| T22 | F2 | FR-06 | PE (inválida) | E | `*.*.d….test` | Rechazo |
| T23 | F2 | FR-06 | VL (10 partes) | P | `p0.….p7.d….test` (10 partes) | 201 |
| T24 | F2 | FR-06 | VL (11 partes) | E | `p0.….p8.d….test` (11 partes) | Rechazo |
| T24b | F2 | FR-06 | VL (comodín, 9 base) | P | `*.p0.….p6.d….test` | 201 |
| T24c | F2 | FR-06 | VL (comodín, 11 base) | E | `*.p0.….p8.d….test` | Rechazo |
| T25 | F3 | FR-07 | TE: SIN → UNMANAGED | P | agregar un usuario existente | 201; `UNMANAGED`; el usuario puede autenticarse |
| T26 | F3 | FR-07 | TE: inválida | E | agregar dos veces | Rechazo; 1 sola membresía |
| T27 | F3 | FR-07 | TE: inválida | E | agregar un id que no existe | Rechazo; 0 miembros |
| T28 | F3 | FR-08 | TE: UNMANAGED → SIN | P | quitar un no gestionado | 204; no listado; la cuenta existe y puede autenticarse |
| T29 | F3 | FR-09 | TE: UNMANAGED → MANAGED | P | `PUT "MANAGED"` | `MANAGED` |
| T30 | F3 | FR-09 | TE: MANAGED → UNMANAGED | P | `PUT "UNMANAGED"` | `UNMANAGED` |
| T31 | F3 | FR-08, FR-09 | TE: MANAGED → eliminado | P | quitar un gestionado | 204; la cuenta no existe (404) y no puede autenticarse |
| T32 | F3 | FR-09 | TE: inválida | E | `PUT "OWNER"` | Rechazo; sigue `UNMANAGED` |
| T33 | F4 | FR-10 | PE (válida) | P | invitar `invitado-…@invitados.test` con nombre | 204; **1** correo a esa dirección con enlace al realm; invitación `PENDING` |
| T34 | F4 | FR-10 | PE (inválida) | E | correo `""` | Rechazo 4xx con mensaje; 0 invitaciones |
| T34b | F4 | FR-10 | PE (inválida) | E | correo `no-es-un-correo` | Rechazo; 0 invitaciones; 0 correos |
| T35 | F4 | FR-11 | ESC | P | reenviar una invitación pendiente | 2 correos en total; sigue 1 invitación |
| T36 | F4 | FR-11 | ESC | P | eliminar una invitación | 204; ya no listada |
| T37 | F4 | FR-10 | PE (válida) | P | invitar a un usuario existente | 204; 1 correo a su dirección; **todavía no** es miembro |
| T38 | F5 | FR-13 | TD R1 | P | habilitada, UNMANAGED | Puede autenticarse |
| T39 | F5 | FR-13 | TD R2 | P | habilitada, MANAGED | Puede autenticarse |
| T40 | F5 | FR-13 | TD R3 | P | deshabilitada, UNMANAGED | Puede autenticarse |
| T41 | F5 | FR-13 | TD R4 | E | deshabilitada, MANAGED | **No** puede autenticarse |
| T42 | F5 | FR-13 | ESC | P | modificar la descripción de una deshabilitada | 204; guardado; miembros intactos |
| T43 | F5 | FR-13 | TE: deshab. → hab. | P | volver a habilitar con un MANAGED | Antes no entra; después sí |
| T44 | F5 | FR-13, FR-10 | PE (inválida) | E | invitar desde una deshabilitada | Rechazo 4xx; 0 invitaciones; 0 correos |
| T45 | F6 | FR-14 | ESC | P | eliminar una organización | 204; `GET` → 404; no listada |
| T46 | F6 | FR-14 | TD (UNMANAGED) | P | eliminar con un miembro UNMANAGED | La cuenta existe y puede autenticarse |
| T47 | F6 | FR-14 | TD (MANAGED) | P | eliminar con un miembro MANAGED | La cuenta no existe y no puede autenticarse |
| T48 | F6 | FR-14 | PE (inválida) | E | eliminar un id inexistente | 404; el número de organizaciones no cambia |
| **U1** | F1, F2 | FR-01, FR-05 | ESC | P | **UI**: crear con nombre, dominio `UI-….Example.TEST` y descripción | Notificación "Organization successfully saved."; la fila muestra el dominio en minúsculas; habilitada |
| **U2** | F1 | FR-02 | ESC | E | **UI**: crear con un nombre ya existente | Notificación de error visible (no la de éxito); sigue habiendo 1 |
| **U3** | **F4 → F3** | FR-10, FR-12, FR-07 | **ESC encadenado A** | P | **UI**: el admin invita → correo → la persona sigue el enlace y se registra | Notificación de enviado; `Pending` en Invitaciones; 1 correo; el registro propone el correo invitado; termina en la consola de cuenta; aparece en Miembros; la invitación desaparece |
| **U4** | **F3 → F5 → F6** | FR-07, FR-13, FR-14 | **ESC encadenado B** | P+E | **UI**: el admin agrega un usuario del realm; se pasa a MANAGED; el admin deshabilita y luego elimina la organización; la persona intenta entrar en cada paso | Listado como miembro; habilitada: entra; deshabilitada: **no entra y ve un mensaje**; eliminada: la cuenta no existe y no entra |
| **U5** | F4 | FR-11 | ESC | E | **UI**: seguir el enlace de una invitación eliminada | No se muestra el formulario de registro; 0 usuarios con ese correo; 0 miembros |
| **U6** | F4 | FR-12 | ESC | E | **UI**: seguir el enlace y registrarse con **otro** correo | Sigue en el registro, con un error; 0 usuarios con el otro correo; 0 miembros |

Total: **51 casos de API** (T01–T48, más T24b, T24c y T34b) y **6 escenarios de UI** (U1–U6). Son 57 tests.

## Anexo B. Sesión exploratoria

**Charter.** Explorar la creación de organizaciones con nombres, alias y dominios inusuales, y de invitaciones con correos inusuales, para descubrir comportamientos que FR-01 a FR-14 no especifican.
Cada sonda quedó automatizada en un script, para que la sesión sea reproducible. El script registra qué se hizo y qué se observó; lo esperado y la clasificación los escribió el equipo, porque son un juicio. X17 y X18 salieron al construir los escenarios de UI.

Clase: **D** = defecto del sistema · **H** = hueco en los requisitos · **A** = aceptable.

| ID | Qué se hizo | Qué se observó | Qué se esperaba | Clase |
|---|---|---|---|---|
| X01 | Nombre `<b>Acme</b><script>alert(1)</script>-…` con alias explícito | 201; se guarda tal cual | Guardarlo es aceptable si toda interfaz lo muestra escapado. **No se verificó en la UI** en esta sesión | H: ningún FR dice qué caracteres admite el nombre. Pendiente: verificar la lista y el detalle en la Admin Console |
| X02 | Dos nombres que solo difieren en mayúsculas (`Mayus-…` / `mayus-…`) | Ambos 201: dos organizaciones distintas | "El nombre es único" no dice si distingue mayúsculas | **H** (PR-4) |
| X03 | Nombre `"  espacios-…  "` | 201; se guarda **con** los espacios | Normalizarlos (como el título del laboratorio), o rechazarlos | **H**. Riesgo: `Acme` y ` Acme` serían dos organizaciones distintas, indistinguibles en la lista |
| X04 | Nombre de 255 caracteres | 201 | — | A |
| X05 | Nombre de **256** caracteres | **500** `"For more on this error consult the server log."`, sin organización | Un rechazo con un mensaje que explique el límite (como cualquier otra entrada inválida, FR-02) | **D → H-2** (y **H**: no hay límite documentado, PR-3) |
| X06 | Dos alias que solo difieren en mayúsculas | Ambos 201 | No especificado | **H** (PR-4) |
| X07 | Dominio con punto final `d….test.` | 400 `Invalid domain format` | Rechazo | A |
| X08 | Dominio de **una sola parte**: `localhost` | **201**; se guarda | FR-06 exige 2 partes base para un **comodín** (`*.com` se rechaza), pero no dice nada de un dominio exacto de 1 parte | **H**. Inconsistente con el espíritu de FR-06: `localhost` como "dominio de la organización" casa con correos `x@localhost` |
| X09 | Dominio con puerto `d….test:8080` | 400 | Rechazo | A |
| X10 | Dominio Unicode `ñandú-….test` | 201; se guarda en Unicode, no en *punycode* | No especificado; un correo `x@xn--…` no casaría | **H** |
| X11 | Dominio con un espacio | 400 | Rechazo | A |
| X12 | El mismo dominio dos veces en la misma organización (`d` y `D`) | 201; queda **uno** (se deduplica en silencio) | Aceptable por FR-05 (es el mismo dominio) | A |
| X13 | Dominio vacío | 400 `Domain name cannot be empty` | Rechazo | A |
| X14 | Invitar dos veces el mismo correo | 2.ª: **409** `User already has a pending invitation`; 1 invitación; 1 correo | No especificado; el comportamiento es razonable | **H** → candidato a requisito y a test |
| X15 | Invitar por correo a quien ya es miembro | **409** `User already a member of the organization`; 0 invitaciones | No especificado; razonable | **H** → candidato a requisito y a test |
| X16 | Invitar `MAYUS-…@X.TEST` | 204; la invitación se guarda en minúsculas y el correo llega a la dirección en minúsculas | Razonable (como FR-05 para dominios) | A (H) |
| X17 | Registrarse por una invitación con `registrationAllowed=false` en el realm | Se muestra el formulario, el registro termina en la consola de cuenta y queda **1 miembro** | La documentación dice que el alta "usa el flujo de autorregistro del realm"; no dice qué pasa si está deshabilitado | **H** (PR-7). Puede ser intencional (la invitación autoriza), pero un admin que deshabilita el registro no lo esperaría |
| X18 | Login de un miembro **gestionado** de una organización **deshabilitada**: solo el usuario, sin contraseña | No pide la contraseña: muestra **"Account is disabled, contact your administrator."** | No especificado | **H**. Revela el estado de una cuenta a quien conozca el usuario. Es un tema de seguridad (fuera del alcance, §2 del enunciado): se reporta como observación |

**Qué debería volverse requisito y test.** Longitud máxima del nombre, el alias y la descripción, con su rechazo (X05); si nombres y alias distinguen mayúsculas (X02, X06); espacios en el nombre (X03); dominios de una sola parte (X08); invitación duplicada o a un miembro (X14, X15); registro por invitación con el autorregistro deshabilitado (X17).
Ninguna de las observaciones de clase H la habría encontrado un test derivado solo de FR-01 a FR-14: un test así solo verifica lo que los requisitos dicen.
