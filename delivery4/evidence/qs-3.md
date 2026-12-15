# QS-3 · Seguridad: ataque de diccionario contra la contraseña de un miembro · Diana

> **Estado:** ejecutado en la máquina de Diana (4 CPU y 6 GB para Docker, sin otros contenedores encendidos,
> imagen `sha256:737499e34b31…`). Cada resultado cita su carpeta de `results/`. Las cifras del PDF se
> repiten en la máquina de referencia (CLAUDE.md).

**Resumen:** sin la táctica, el atacante entra en el intento 50 (FAIL 3/3). Con bloqueo temporal, 0 logins
(PASS 3/3). La variación muestra que el bloqueo frena el ataque pero no lo impide (FAIL 3/3), y su costo es que
un atacante puede dejar fuera al dueño de la cuenta 61 s.

## 1. Escenario

**Riesgo.** Keycloak es el único punto de acceso: una cuenta tomada da entrada a todas las aplicaciones.
La detección de fuerza bruta **viene desactivada** (`brute-force.adoc:16`; en el código, `RealmManager.java:308`),
y la base de D4 no la activa (`scripts/generar-realm.py`).

| Elemento | QS-3 |
|---|---|
| **Fuente** | Un atacante externo, sin autenticar, que conoce un nombre de usuario válido |
| **Estímulo** | 100 intentos de login sobre esa cuenta con un diccionario, uno cada 1,5 s; la contraseña correcta está en la posición 50 |
| **Artefacto** | El endpoint de *token* del realm `team-f`, por el punto de entrada |
| **Entorno** | Sistema desplegado en operación normal, con la configuración de seguridad por defecto del realm y el contador de fallos en cero |
| **Respuesta** | El sistema detecta la serie de fallos y resiste: deja de aceptar intentos sobre la cuenta, incluso con la contraseña correcta |
| **Medida de la respuesta** | **0 logins exitosos del atacante** en los 100 intentos. Fuente: **[Suposición]** del equipo. La posición 50 supera los 30 fallos que Keycloak usa por defecto cuando la protección está activa (`brute-force.adoc:86-88`) |

## 2. Diseño de la prueba

**Modelo de ataque** (Lab 4 §7.1)

| Elemento | Contenido |
|---|---|
| Activo | Las cuentas de los miembros de las organizaciones |
| Atacante | Externo, sin autenticar, con acceso HTTP al punto de entrada y un usuario válido (`miembro-00042`) |
| Punto de entrada | `POST /realms/team-f/protocol/openid-connect/token` (cliente `sq-login`, *password grant*) por HAProxy |
| Caso de abuso | Probar un diccionario de contraseñas sobre una sola cuenta |
| Clase de debilidad | CWE-307, sin límite de intentos de autenticación (STRIDE: *spoofing*) |

**Enfoque:** explotación de debilidades. **Exploit = respuesta 200 con `access_token`.**

| Elemento del escenario | Elemento de la prueba |
|---|---|
| Fuente, estímulo | `quality/qs-3/ataque.py`: 100 contraseñas, una cada 1,5 s (y nunca a menos de 1,1 s de la respuesta anterior, para no activar *Quick Login Check*); la correcta en la 50 |
| Artefacto | `http://localhost:28080/realms/team-f/protocol/openid-connect/token` |
| Entorno | `down -v` + `up --wait` antes de cada repetición (contador en cero). **Control previo:** la contraseña correcta entra; si no, INCONCLUSO. Después del control se vuelve a desplegar. La configuración real de fuerza bruta se lee por la API admin y se guarda en `config-realm.json` |
| Respuesta | Código, error y `access_token` de cada intento → `intentos.csv` |
| Medida y veredicto | `MAX_EXITOSOS = 0` en `ataque.py`; PASS si 0 respuestas con `access_token`. Exit 0 PASS · 1 FAIL · 3 INCONCLUSO |

## 3. Implementación y ejecución

```bash
bash quality/qs-3/correr.sh base                 # primer veredicto: 3 repeticiones, configuración por defecto
bash quality/qs-3/correr.sh bloqueo              # táctica, mismo estímulo, mismo entorno, mismo umbral
bash quality/qs-3/correr.sh bloqueo variacion    # variación: 30 fallos, pausa de 65 s, la correcta
docker compose up -d --wait && bash quality/qs-3/herramientas.sh      # candidatos: ZAP, Trivy, X18
```

Hipótesis escrita antes de correr: base → FAIL; bloqueo → PASS; variación → FAIL. Las tres se cumplieron.

| Corrida | Rep. 1 | Rep. 2 | Rep. 3 | Veredicto | Carpeta |
|---|---|---|---|---|---|
| Base (`bruteForceProtected=false`) | 1 login (#50, 200 con *token*) | 1 (#50) | 1 (#50) | **FAIL** | `results/qs-3/20261214-223443-base-ataque` |
| Bloqueo (táctica, `true`) | 0; #50 → 400 `Invalid user credentials` | 0 | 0 | **PASS** | `results/qs-3/20261214-231003-bloqueo-ataque` |
| Bloqueo, variación (30 fallos, pausa de 65 s, la correcta) | 1 (#31) | 1 (#31) | 1 (#31) | **FAIL** | `results/qs-3/20261214-233156-bloqueo-variacion` |

- En la base, las 99 contraseñas malas reciben `400 invalid_grant` y la cuenta nunca se bloquea.
- Con la táctica, las 100 respuestas son `400 invalid_grant`: la cuenta bloqueada responde **igual** que una
  contraseña mala, así que el atacante no puede saber que lo bloquearon.
- En todas las repeticiones, el control previo (la contraseña correcta entra) pasó y hubo 0 intentos sin
  respuesta. El intervalo real entre intentos nunca bajó de 1,19 s.
- Primera corrida de la táctica (`20261214-230347-bloqueo-ataque`): INCONCLUSO 3/3 porque faltaba
  `deploy/overlays/qs-3-bloqueo.yml` en la máquina. El sistema no arrancó; no es un resultado.

## 4. Herramientas y triage (PDF §3.3: la evidencia es el exploit, no el reporte)

Carpeta: `results/qs-3/20261215-103121-herramientas` (base, sin táctica).

| Hallazgo | Herramienta | ¿Exploit reproducible? | Clasificación | Razón |
|---|---|---|---|---|
| Sin límite de intentos (CWE-307) | Propia (`ataque.py`) | **Sí**: *token* en el intento 50, 3/3 | **Confirmado** | Es QS-3; lo corrige la táctica |
| D3:X18, "Account is disabled" antes de la contraseña (CWE-204) | Propia (`x18.py`) | **Sí**: sin contraseña, el gestionado de una organización deshabilitada recibe 400 y el mensaje; el inexistente y el habilitado reciben 200 y la página de contraseña | **Confirmado** | Permite enumerar cuentas; fuera del umbral de QS-3 |
| CVE-2026-136270, glibc (HIGH, `fixed` en 2.34-290.el9_9.2) | Trivy 0.58.1 `image` | No intentado | **No confirmado** | Escalamiento en programas AT_SECURE (setuid); Keycloak no corre así. Se corrige actualizando la imagen base |
| CVE-2026-102554, Guava 33.6.0 (HIGH, deserialización) | Trivy 0.58.1 `image` | No intentado | **No confirmado** | No se encontró cómo hacer llegar datos a esa deserialización desde el punto de entrada |
| AVD-DS-0002, contenedor como root (HIGH) | Trivy 0.58.1 `config` | No aplica | **Falso positivo para QS-3** | Es `experiments/qs-6/Dockerfile`, no el despliegue de Keycloak |
| 8 avisos (CSP, Permissions-Policy, aislamiento contra Spectre, comentarios, *timestamps*…) | ZAP baseline | No | **Endurecimiento, no explotable** | Faltan cabeceras recomendadas; FAIL-NEW: 0, PASS: 59 |

Primera corrida de `x18.py`: las 3 clases recibieron "Restart login cookie not found" porque la sonda no
reenviaba las cookies de la sesión de login. Se corrigió el script, y ahora marca INCONCLUSO si vuelve a
pasar. El resultado de arriba es el de la sonda corregida.

## 5. Diagnóstico, táctica y segunda verificación

**Diagnóstico** (confirmado en `config-realm.json` de la corrida base): la decisión que explica la respuesta es
la configuración por defecto del realm, `bruteForceProtected=false` (`RealmManager.java:308`). Keycloak no
cuenta ni frena los fallos.

| Táctica | Categoría (Bass et al.) | Implementación | Patrón |
|---|---|---|---|
| Bloqueo temporal de la cuenta | Reaccionar a ataques: restringir el login | `deploy/overlays/qs-3-bloqueo.yml` + `quality/qs-3/realm-bloqueo.py`: valores por defecto de Keycloak, explícitos (30 fallos, +60 s, máx. 15 min, estrategia *Multiple*) | — |

**Costo** (`results/qs-3/costo-sin-bloqueo`, `results/qs-3/costo-con-bloqueo`; una corrida de cada uno):

| Sonda | Sin táctica | Con táctica |
|---|---|---|
| C1 El dueño, tras 30 fallos del atacante: ¿entra? ¿cuánto queda fuera? | Entra de inmediato | **Fuera 61 s** |
| C2 Usuario que falla 3 veces (cada 3 s) y acierta | Entra | Entra |
| C3 Reintento rápido (2 fallos a 0,3 s) y acierta | Entra de inmediato | **Fuera 61 s** |

- **C1 (denegación de servicio):** quien solo conoce un nombre de usuario puede dejar fuera al dueño, y repetirlo.
  Es el compromiso que la documentación de Keycloak advierte sobre esta función.
- **C3 (usabilidad):** la táctica también activa *Quick Login Check*: dos fallos con menos de 1 s de diferencia
  (doble clic, reenvío del formulario) bloquean la cuenta 60 s. No lo esperábamos.

**Variación:** con bloqueo temporal, un atacante paciente vuelve cuando vence el plazo y entra (FAIL 3/3). La
táctica **frena** el ataque; no lo impide. Para impedirlo, haría falta una táctica complementaria (segundo
factor, límite por IP), que queda fuera de esta entrega.

**Regresión** (CLAUDE.md, regla 8): con `qs-3-bloqueo.yml` activo (verificado en `entorno.txt`), la suite de D3
da **56 PASS, FAIL T24**, igual que la referencia: `results/regresion/20261215-112305`. Queda pendiente para
REQ-04: QS-1, QS-2, QS-4, QS-5 y QS-6 con la táctica, y el choque réplicas (QS-4) × contador de fallos
(`-f deploy/overlays/qs-4-replicas.yml -f deploy/overlays/qs-3-bloqueo.yml`).

## 6. Limitaciones

- Un PASS dice que **este** ataque no funcionó. No cubre una contraseña contra muchas cuentas (*password spraying*),
  ni un ataque distribuido desde muchas IP, ni el robo de la base de contraseñas (ataque fuera de línea).
- El bloqueo temporal **frena**, no impide: la variación lo mostró.
- El costo se midió una sola vez (sin repeticiones).
- X18 (enumeración de cuentas) está confirmado pero no se corrige aquí: necesita su propio escenario y su
  propia táctica.
- Los dos CVE de Trivy no se investigaron a fondo; se reportan como no confirmados, no como descartados.
- El atacante y el sistema están en la misma máquina, sin red de por medio: los tiempos no valen para producción.
