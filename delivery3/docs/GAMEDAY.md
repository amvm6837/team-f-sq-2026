# Gameday — Pruebas de sistema de Delivery 3 (Keycloak · Organizations) · Equipo F

Script: `docs/gameday.sh`. Todas las cifras de esta guía salen de corridas reales en `results/`. La de referencia es `results/20261207-191148-referencia`.

---

## 1. Resumen

| Qué | Valor |
|---|---|
| Sistema bajo prueba | Keycloak `999.0.0-SNAPSHOT` (`main@d22c7c58`), feature **Organizations**, tratado como **caja negra** |
| Despliegue | `docker compose up -d --wait`: Keycloak + PostgreSQL + Mailpit, con el realm `team-f` importado |
| Requisitos | 14 FR (FR-01 a FR-14) sobre 6 funcionalidades (F1 a F6) |
| Casos | **57**: 51 por API (`T##`, la amplitud) y 6 escenarios de UI (`U#`, los flujos de extremo a extremo) |
| Resultado de referencia | **56 PASS, 1 FAIL (T24)**. T24 encontró un **defecto real (H-1)**: se acepta un dominio de 11 partes cuando el límite documentado es 10 |
| Stack | Python 3.12 · pytest 8.3.4 · requests 2.32.3 · Selenium 4.27.1 + Chromium *headless* · Mailpit · Docker Compose |
| Runner | `bash scripts/run-system-tests.sh`. Exit 0 = todo PASS, 1 = algún FAIL, 3 = todo INCONCLUSO |
| Evidencia por corrida | `pytest.log`, `veredictos.txt/json`, `trazabilidad.txt` (FR → tests → veredicto), `entorno.txt` y una captura `.png` por cada fallo de UI |

**La idea en una frase:** se estimula el sistema solo por su frontera (la API pública y la UI) y se observa solo en la frontera (respuesta HTTP, pantalla, *token* de login y correo saliente en Mailpit). Ningún test lee la base de datos, los logs ni el código.

---

## 2. Gameday: guion

Un gameday es un ensayo controlado. **Antes** de cada ronda se escribe la hipótesis, después se rompe algo a propósito y al final se compara lo observado con lo predicho. Lo que se pone a prueba aquí no es Keycloak, sino **la suite**: ¿detecta lo que debe, no inventa defectos y vuelve limpia al estado base?

### 2.1 Cómo correrlo

```bash
cd delivery3
bash docs/gameday.sh                # completo, sin E1.2 (≈ 8-12 min)
bash docs/gameday.sh --pausa        # se detiene antes de cada ronda: para presentarlo en vivo
bash docs/gameday.sh --rapido       # despliegue + línea base + E1.1 + reversión (≈ 3 min)
bash docs/gameday.sh --con-e12      # agrega E1.2 (construye una imagen mutada; necesita ../keycloak)
bash docs/gameday.sh --limpio       # empieza con docker compose down -v (estado inicial)
```

En Windows se corre desde Git Bash. El exit es 0 si todas las rondas salen como se predijo, 1 si alguna se desvía y 2 si falta un prerrequisito (Docker o la imagen).

### 2.2 Roles sugeridos (3 personas)

| Rol | Qué hace |
|---|---|
| **Facilitador** | Lee la hipótesis de cada ronda en voz alta **antes** de lanzarla y pregunta "¿qué esperamos ver?" |
| **Operador** | Ejecuta el script (con `--pausa`) y abre la carpeta de `results/` de la ronda |
| **Observador** | Anota en el marcador si hubo desviación y, si la hubo, por qué (¿sistema, entorno o test?) |

### 2.3 Rondas

| # | Ronda | Qué se rompe | Hipótesis (lo que debe pasar) | Lección | Referencia real |
|---|---|---|---|---|---|
| R0 | Prerrequisitos | — | Docker encendido y la imagen `team-f/keycloak:…-d22c7c58` presente | Sin entorno no hay prueba | — |
| R1 | Despliegue | — | `up -d --wait` termina con exit 0. El *healthcheck* es `GET /realms/team-f` → 200 | "Listo" significa que el realm está importado, no solo que el proceso arrancó (D-5) | `despliegue-REQ-01.md` |
| R2 | Línea base | — | **56 PASS, 1 FAIL = T24**, exit 1 | Un FAIL esperado es un **defecto real** (H-1); no se "arregla" el test | `…-191148-referencia` |
| R3 | **E1.1** | `docker compose stop keycloak` | **57 INCONCLUSO**, 0 FAIL, exit 3 | **Inconcluso no es fallo**: el criterio de entrada evita reportar 57 defectos falsos | `…-190025-E1.1` |
| R4 | **E2.1** | El cliente `account-console` queda sin *redirect URIs* | La API sigue igual; **U3 y U4 pasan a FAIL** | Hay defectos que **solo ve la UI** | `…-190323-E2.1` |
| R5 | **E1.3** | `frontendUrl=http://localhost:18080` (la URL "de producción") | **U3 a U6 pasan a FAIL**; la API sigue igual | Cada diferencia con producción es un riesgo. Estos FAIL son **del entorno**, no del sistema | `…-190234-E1.3` |
| R6 | **E2.3** | Vigencia de las invitaciones de 12 h a 10 min | **Nada cambia** (solo T24) | Lo que la especificación no fija, no se verifica: es una pregunta de **aceptación** | `…-190431-E2.3` |
| R7a | **E2.2a** | El Page Object deja de esperar (`E22_WAIT=none`) | **No determinista**: puede fallar U3 o U4. Es una ronda informativa | Sin esperas, el veredicto depende de una carrera (*flaky test*) | `…-190515/190636/190701-E2.2a` |
| R7b | **E2.2b** | `sleep(1)` en lugar de esperar una condición | 6/6 PASS, pero ≈ 50 % más lento (40,5 s frente a ≈ 27 s) | Un tiempo fijo "funciona" hasta que la máquina es más lenta | `…-190543-E2.2b` |
| R8 | **E1.2** (opcional) | Mutación `parts < MIN_DOMAIN_PARTS` → `<=` en `Organizations.java` | **Solo T19 pasa a FAIL** (más T24). Los 6 escenarios de UI pasan | La amplitud la da la API: un caso de **valor límite** atrapa la mutación y la UI no la ve | `…-190133-E1.2` |
| R9 | Reversión | — | Otra vez exactamente la línea base | Cada experimento **revierte** lo que cambió y se comprueba | `…-190731`, `…-190803` |

### 2.4 Qué hacer si una ronda sale con DESVIACIÓN

1. Abrir `results/<carpeta>/veredictos.txt`. Cada FAIL trae `archivo:línea` y el mensaje de la aserción.
2. Si es de UI, mirar la captura `.png` de esa carpeta.
3. Clasificar el fallo: ¿**sistema** (un defecto), **entorno** (como E1.3) o **test** (como E2.2a)?
4. Solo después, y **fuera del veredicto**, se puede leer el código de Keycloak para diagnosticar.
5. Para volver al estado inicial: `docker compose down -v && docker compose up -d --wait`.

### 2.5 Preguntas para cerrar el gameday

- ¿Por qué E1.1 da exit 3 y no 1? ¿Qué pasaría en CI si diera 1?
- E1.2 lo detecta un caso de API, y E2.1 solo un escenario de UI. ¿Qué dice eso sobre la pirámide 51/6?
- En E1.3, el criterio de entrada no se activó. ¿Cómo se mejora? (Por ejemplo, que también siga un enlace del realm desde el runner.)
- En E2.3, ¿un cambio de vigencia de 12 h a 10 min es un defecto? ¿Quién lo decide?

---

## 3. Cómo se prueba cada parte del sistema

En todas las partes se aplica el mismo patrón: **estímulo** por la API o la UI → **observación** en la frontera → **veredicto** contra el FR (no contra lo que el sistema "suele hacer").

| Parte | Requisitos | Qué se prueba | Cómo (técnica · estímulo → observación) | Por qué | Casos |
|---|---|---|---|---|---|
| **F1 Crear organización** | FR-01 a FR-03 | Nombre obligatorio y único, campos opcionales, reglas del alias (caracteres, unicidad, que no cambie) | **Partición de equivalencia**: nombres válidos, vacíos, en blanco y duplicados; alias válidos e inválidos · `POST /organizations` → código 201/400/409, mensaje de error, y que **el número de organizaciones no cambie** si se rechaza | Es la puerta de entrada de todo lo demás. Un nombre o alias duplicado rompe la identificación de la organización en los flujos de login | T01–T15 |
| **F2 Dominios** | FR-04 a FR-06 | Un dominio no se comparte entre organizaciones, se guarda en minúsculas y tiene una forma válida (comodín, número de partes) | **Partición de equivalencia + valores límite**: 2 y 1 partes base con comodín; 10 y 11 partes · `POST` con el dominio → aceptado o rechazado, y el dominio guardado | El dominio decide a qué organización llega un usuario por su correo, así que un error aquí manda gente a la organización equivocada. **Aquí está H-1 (T24)** | T16–T24c |
| **F3 Miembros** | FR-07 a FR-09 | Agregar, quitar, cambiar el tipo UNMANAGED ↔ MANAGED y qué pasa con la cuenta | **Transición de estados** (sin membresía → UNMANAGED ↔ MANAGED → quitado), incluidas las transiciones inválidas · API de miembros → lista de miembros, `membershipType`, si la cuenta existe y **si puede autenticarse** (un *token* real con el cliente `sq-login`) | Quitar un miembro gestionado **borra la cuenta**: es una pérdida de datos irreversible | T25–T32 |
| **F4 Invitaciones** | FR-10 a FR-12 | Invitar envía **un** correo con un enlace, reenviar envía otro, eliminar invalida el enlace, y registrarse exige el correo invitado | **Partición de equivalencia** (correos válidos e inválidos) · API → **buzón de Mailpit** filtrado por destinatario (el punto de observación externo) y la lista de invitaciones | El correo sale hacia un sistema externo, así que es una salida observable. Si no se mira el buzón, "invitar" solo se verifica a medias | T33–T37 |
| **F5 Habilitar / deshabilitar** | FR-13 | Si la organización está deshabilitada, los miembros gestionados no entran y los no gestionados sí. Se puede seguir gestionando y no se puede invitar | **Tabla de decisión**: habilitada × tipo de membresía → ¿se autentica? · `PUT enabled` → intento de **login real** (*token*) | Es un control de acceso: un error aquí deja entrar a quien no debe, o deja fuera a quien sí debe entrar | T38–T44 |
| **F6 Eliminar** | FR-14 | La organización desaparece, sus miembros gestionados se borran y los no gestionados permanecen | **Tabla de decisión**: tipo de membresía → ¿la cuenta sobrevive? · `DELETE` → `GET` da 404, y se consulta si el usuario existe y si puede entrar | Es una operación destructiva y en cascada | T45–T48 |
| **UI (extremo a extremo)** | FR-01, 02, 05, 07, 10–14 | Lo que ve y hace una persona: el administrador en la Admin Console, la persona invitada en el login | **Escenarios** (curso principal y de excepción) con **Page Object** (`pages.py`) y esperas por condición · Selenium en el navegador → pantalla, notificaciones y URL; se confirma por API. **U3** encadena F4 → F3, y **U4** encadena F3 → F5 → F6 | Hay defectos que la API no ve (E2.1, E1.3): redirecciones, clientes de UI, enlaces en correos | U1–U6 |
| **Criterio de entrada** | — | Que el sistema esté disponible **antes** de juzgarlo | *Fixture* de sesión en `conftest.py`: `GET /realms/team-f` y Mailpit `/api/v1/info`. Si alguno falla, **skip → INCONCLUSO** | Así no se confunde "no estaba desplegado" con "tiene defectos" (E1.1) | todos |
| **Trazabilidad** | todos | Cada FR tiene casos y cada caso tiene un veredicto | Marcador `@pytest.mark.fr("FR-xx")` + *hooks* de pytest → `trazabilidad.txt` | Responde "¿qué requisito falla?", no solo "¿qué test falla?" | — |
| **Sesión exploratoria** | más allá de los FR | Entradas inusuales: HTML, 256 caracteres, Unicode, puertos en el dominio… | `scripts/exploratoria.py` (X01–X18): registra lo hecho y lo observado. La clasificación es manual | Encuentra lo que la especificación no dice. Ahí apareció **H-2**: un nombre de 256 caracteres da un error 500 genérico | X01–X18 |

**Datos:** cada test crea sus propios datos con un sufijo único (`-<8 hex>`). No se limpia entre tests y ningún test depende de otro. `docker compose down -v` vuelve todo al estado inicial.

---

## 4. Frameworks: cuál se usa, por qué ese y por qué no otro

| Pieza | Elegido | Por qué | Alternativas descartadas y motivo |
|---|---|---|---|
| **Motor de pruebas** | **pytest 8.3.4** | **Fixtures** con alcance (criterio de entrada por sesión, cliente API compartido, navegador por test). `parametrize` convierte las tablas de PE, VL y TD en casos con el ID del diseño (`[T19]`). **Marcadores** propios (`fr`) para la trazabilidad. **Hooks** (`pytest_runtest_makereport`, `pytest_terminal_summary`) para la matriz, los veredictos y las capturas. `skip` da el veredicto INCONCLUSO. Además, es el stack del **Lab 3**, el modelo a imitar | **unittest**: no tiene fixtures con alcance ni parametrización de primera clase, y habría más código repetido. **JUnit + RestAssured** (el stack de Keycloak): invita a usar el *testsuite* interno de Keycloak, que deja de ser caja negra, y se aleja del lab. **Robot Framework**: la capa de *keywords* añade indirección sin aportar en un equipo que ya programa en Python. **Postman/Newman**: sirve para peticiones sueltas, pero no para flujos con estado, correo, login real y UI en la misma corrida, ni para una trazabilidad por FR |
| **Cliente HTTP** | **requests 2.32.3** | Es síncrono y simple, maneja *form* y JSON, y una `Session` reutiliza conexiones. La API de Keycloak es REST clásica | **httpx**: su ventaja es la asincronía, que aquí no aporta (los tests son secuenciales). **curl en scripts**: no deja hacer aserciones ni componer fixtures |
| **UI** | **Selenium 4.27.1** + Chromium/chromedriver de Debian | Es el estándar **W3C WebDriver** y lo usa el lab. Chromium y chromedriver salen del **mismo paquete**, así que sus versiones siempre coinciden y no se descarga nada. Con `WebDriverWait`, las esperas son **explícitas y visibles**: eso es justamente lo que el experimento **E2.2** necesita poder quitar o cambiar | **Playwright**: su *auto-wait* esconde la espera dentro del framework, así que E2.2 (sin espera o con `sleep`) no se podría demostrar. Además descarga sus propios navegadores. **Cypress**: es JavaScript, corre dentro del navegador y tiene restricciones entre orígenes, y el flujo de Keycloak salta entre la Admin Console, el login y la cuenta |
| **Patrón de UI** | **Page Object** (`pages.py`) | Todos los selectores y esperas están en un solo lugar: si la Admin Console cambia, se toca un archivo y los tests siguen leyéndose como el escenario | Selectores dentro de los tests: frágil y repetido |
| **Observación del correo** | **Mailpit v1.33.1** | Es un SMTP real con una **API HTTP** para buscar por destinatario y leer el enlace. Hace el papel del *journal* de WireMock del lab | **MailHog**: sin mantenimiento. **Un SMTP real**: no se puede observar de forma automática ni aislada |
| **Entorno** | **Docker Compose** (y el runner como servicio con el perfil `tests`) | Despliegue con **un comando**, *healthcheck* sobre el realm importado y versiones fijadas por *digest*. El runner corre **dentro** de la red, así que solo hace falta Docker Desktop | Instalar Python y Chrome en cada máquina: versiones distintas, resultados distintos. Kubernetes: sobra para un sistema de 3 servicios |

---

## 5. Comandos de referencia

```bash
docker compose up -d --wait                         # desplegar
bash scripts/run-system-tests.sh                    # suite completa
bash scripts/run-system-tests.sh -k ui_scenarios    # solo UI
bash scripts/run-system-tests.sh -k "f2"            # solo dominios
bash scripts/experimento.sh E2.1                    # un experimento suelto (aplica, corre y revierte)
docker compose --profile tests run --rm -T --entrypoint python system-tests ../scripts/exploratoria.py
docker compose down -v                              # volver al estado inicial
```
