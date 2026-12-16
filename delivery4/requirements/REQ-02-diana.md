# REQ-02 — Diana · Seguridad

Archivos propios: `quality/qs-3/`, `results/qs-3/`, `evidence/qs-3.md` y `deploy/overlays/qs-3-*.yml`.

---

## HU-3 · Seguridad (QS-3)
**Como** administrador de una organización, **quiero** que nadie pueda adivinar la contraseña de un miembro probando un diccionario, **para** que una contraseña débil no abra la puerta a todas las aplicaciones.

**Riesgo.** Keycloak es el único punto de acceso: una cuenta tomada da entrada a todo. La documentación dice que la detección de fuerza bruta **viene desactivada** (`brute-force.adoc:16`; en el código, `RealmManager.java:308`).

| Elemento | QS-3 |
|---|---|
| **Fuente** | Un atacante externo, sin autenticar, que conoce un nombre de usuario válido |
| **Estímulo** | 100 intentos de login sobre esa cuenta con un diccionario, uno cada 1,5 s; la contraseña correcta está en la posición 50 |
| **Artefacto** | El endpoint de *token* del realm `team-f`, por el punto de entrada |
| **Entorno** | Sistema desplegado en operación normal, con la configuración de seguridad por defecto del realm y el contador de fallos en cero |
| **Respuesta** | El sistema detecta la serie de fallos y resiste: deja de aceptar intentos sobre la cuenta, incluso con la contraseña correcta |
| **Medida de la respuesta** | **0 logins exitosos del atacante** en los 100 intentos. Fuente: **[Suposición]** del equipo. La posición 50 supera los 30 fallos que Keycloak usa por defecto cuando la protección está activa (`brute-force.adoc:86-88`, *Max Login Failures*) |

**Modelo de ataque.** Activo: las cuentas de los miembros. Punto de entrada: endpoint de *token*. Debilidad: CWE-307, sin límite de intentos de autenticación (STRIDE: *spoofing*).

**Hipótesis (no es un resultado).** FAIL: el intento 50 obtiene un *token*.

**Diseño de la prueba**
- Enfoque: explotación de debilidades. Un script propio recorre el diccionario y guarda número de intento, hora, código y error. **Exploit = respuesta con `access_token`**.
- Control previo: la contraseña correcta funciona con el contador en cero. Si no, la corrida es INCONCLUSA. Después del control se reinician los datos.
- El ritmo de 1,5 s es deliberado: por debajo de 1 s actúa otra regla (*Quick Login Check*) y se mediría otra cosa.
- 3 corridas, con datos reiniciados.

**Herramientas: dan candidatos, no veredictos**
- [x] ZAP *baseline* contra el punto de entrada, y Trivy sobre la imagen de Keycloak. *(15-dic, `results/qs-3/20261215-103121-herramientas`)*
- [x] *(15-dic, `evidence/qs-3.md` §4)* Triage en una tabla: hallazgo, herramienta, confirmado o falso positivo, razón.
- [x] *(15-dic: **confirmado** con `x18.py`)* Candidato propio: `D3:X18`. El login de un miembro gestionado de una organización deshabilitada revela "Account is disabled" antes de pedir la contraseña. Confirmarlo con un exploit reproducible.

**Tácticas candidatas** (decide Diana, después del diagnóstico)

| Táctica | Categoría | Costo esperado |
|---|---|---|
| Activar el bloqueo temporal de Keycloak | Reaccionar a ataques: bloquear la cuenta | Un atacante puede **bloquear a propósito** a un miembro legítimo (`brute-force.adoc:286`) |
| Limitar peticiones por IP en HAProxy | Resistir ataques: limitar el acceso | Puede afectar a QS-2: toda la carga sale de una sola IP. **Avisar a Jeyson** |
| Exigir segundo factor | Resistir ataques: autenticar actores | Más pasos para el usuario y más soporte |

**Tareas**
- [x] Aprobar o ajustar el estímulo y el umbral antes de correr. *(12-dic)*
- [x] Script del ataque y veredicto (3 corridas): **FAIL**, *token* en el intento 50, 3/3. *(14-dic)*
- [x] Diagnóstico (`bruteForceProtected=false`), táctica (bloqueo temporal, `deploy/overlays/qs-3-bloqueo.yml`) y la misma prueba otra vez: **PASS** 3/3. *(14-dic)*
- [x] Medir el costo *(15-dic: el dueño queda fuera 61 s; 3 fallos y acierto entra; 2 fallos rápidos lo bloquean 61 s)*: durante el bloqueo, ¿entra el dueño de la cuenta? Un usuario que falla 3 veces y acierta, ¿entra?
- [x] *(14-dic: **FAIL** 3/3, entra en el intento 31 tras esperar 65 s)* Variación (cambia el estímulo): con bloqueo **temporal**, la cuenta vuelve a aceptar intentos al vencer el plazo. Probar con la contraseña correcta justo después. Muestra cuánto frena la táctica, no solo si frena.
- [x] [`evidence/qs-3.md`](../evidence/qs-3.md), con el triage de ZAP, Trivy y `D3:X18` (confirmado). *(15-dic)*

**Limitación que hay que declarar.** Un PASS dice que *este* ataque no funcionó. No cubre probar una contraseña contra muchas cuentas, ni un ataque distribuido.

## Bitácora
- **2026-12-14/15** — Hecho en la máquina de Diana (4 CPU, 6 GB, imagen `737499e34b31…`). Detalle y carpetas en [`evidence/qs-3.md`](../evidence/qs-3.md). La primera corrida con la táctica (`20261214-230347-bloqueo-ataque`) quedó INCONCLUSA porque faltaba el overlay; no es un resultado.
