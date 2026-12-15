# QS-3 · Seguridad: ataque de diccionario contra la contraseña de un miembro · Diana

> **Estado:** prueba lista, **sin correr**. Todo lo marcado *(pendiente)* se llena desde `results/qs-3/`.
> Nada de este archivo es un resultado hasta que cite su carpeta (CLAUDE.md, regla 2).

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

**Hipótesis (no es un resultado):** base → FAIL (el intento 50 obtiene un *token*); bloqueo → PASS (el fallo 30
bloquea 60 s y el intento 50 cae dentro); variación → FAIL (al vencer el bloqueo, la cuenta acepta de nuevo).

| Corrida | Rep. 1 | Rep. 2 | Rep. 3 | Veredicto | Carpeta |
|---|---|---|---|---|---|
| Base | *(pendiente)* | | | | |
| Bloqueo (táctica) | *(pendiente)* | | | | |
| Bloqueo, variación | *(pendiente)* | | | | |

## 4. Herramientas y triage (PDF §3.3: la evidencia es el exploit, no el reporte)

| Hallazgo | Herramienta | ¿Exploit reproducible? | Clasificación | Razón |
|---|---|---|---|---|
| Sin límite de intentos (CWE-307) | Propia (`ataque.py`) | *(pendiente)* | | |
| D3:X18, "Account is disabled" antes de la contraseña | Propia (`x18.py`) | *(pendiente)* | | |
| *(alertas de ZAP)* | ZAP baseline 2.16.1 | | | |
| *(vulnerabilidades HIGH/CRITICAL de la imagen)* | Trivy 0.58.1 `image` | | | |
| *(configuración)* | Trivy 0.58.1 `config` | | | |

## 5. Diagnóstico, táctica y segunda verificación

**Diagnóstico** *(confirmar con la corrida base)*: la decisión que explica la respuesta es la configuración por
defecto del realm, `bruteForceProtected=false` (`RealmManager.java:308`): Keycloak no cuenta ni frena los fallos.

| Táctica | Categoría (Bass et al.) | Implementación | Patrón |
|---|---|---|---|
| Bloqueo temporal de la cuenta | Reaccionar a ataques: restringir el login | `deploy/overlays/qs-3-bloqueo.yml` + `quality/qs-3/realm-bloqueo.py`: valores por defecto de Keycloak, explícitos (30 fallos, +60 s, máx. 15 min, estrategia *Multiple*) | — |

**Costo** (`python quality/qs-3/costo.py <carpeta>`, con y sin la táctica) *(pendiente)*:

| Sonda | Sin táctica | Con táctica |
|---|---|---|
| C1 El dueño, tras 30 fallos del atacante: ¿entra? ¿cuánto queda fuera? | | |
| C2 Usuario que falla 3 veces y acierta | | |
| C3 Reintento rápido (2 fallos a 0,3 s) y acierta | | |

**Regresión** (CLAUDE.md, regla 8): con el overlay desplegado, `bash scripts/regresion.sh` (referencia 56 PASS,
FAIL T24) *(pendiente)*, y QS-1, QS-2, QS-4, QS-5 y QS-6 en REQ-04. Choque a mirar: réplicas (QS-4) × contador de
fallos: `-f deploy/overlays/qs-4-replicas.yml -f deploy/overlays/qs-3-bloqueo.yml`.

## 6. Limitaciones

- Un PASS dice que **este** ataque no funcionó. No cubre una contraseña contra muchas cuentas (*password spraying*),
  ni un ataque distribuido desde muchas IP, ni el robo de la base de contraseñas (ataque fuera de línea).
- El bloqueo temporal **frena**, no impide: la variación mide cuánto.
- El atacante y el sistema están en la misma máquina, sin red de por medio: los tiempos no valen para producción.
