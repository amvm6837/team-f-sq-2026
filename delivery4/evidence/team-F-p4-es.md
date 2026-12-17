# Entrega 4: Verificación no funcional a nivel de sistema

**Software Quality 2026-II · Equipo F · Sistema bajo prueba: Keycloak (feature *Organizations* y la autenticación de sus miembros)**

Todas las cifras y todos los veredictos de este documento salen de ejecuciones reales. Cada corrida deja su evidencia (salida de la herramienta, resumen con el veredicto, `entorno.txt` con la máquina, los límites y las imágenes) en una carpeta del repositorio del equipo, enlazada junto a la cifra.

Referencia metodológica: *Laboratory 4 — Non-Functional System-Level Verification*. Cada escenario sigue la misma cadena: escenario → modelo del estímulo → prueba → veredicto → diagnóstico → táctica → **la misma prueba otra vez** → regresión de los demás escenarios.

**Convenciones de este documento**

| Código | Significa |
|---|---|
| QS-1 a QS-6 | Escenarios de atributos de calidad (§3) |
| QS-2b, QS-3v, QS-6b | Variaciones: cambian un elemento del escenario y heredan los otros cinco |
| PASS / FAIL / INCONCLUSO | Veredicto de la medida contra el umbral. INCONCLUSO = el sistema no estaba disponible o el entorno no se reprodujo; nunca cuenta como FAIL |
| p95 | Percentil 95 del tiempo de respuesta, medido en el cliente |
| **[Suposición]** | Umbral o decisión que fijó el equipo, sin fuente externa. Se fijó **antes** de la primera corrida y no se movió |
| D2:H-1, D3:H-2, D3:X18 | Defectos y observaciones de entregas anteriores, con el número de entrega como prefijo |
| H-1 a H-4 | Hallazgos de esta entrega (§7.1) |

---

## 1. Equipo

**Equipo F.**
Integrantes: **Jeyson Steven Amado Aguillon, Sergio Arévalo, Juan David Carranza Sánchez, Luis Hernán Gómez Banoy, Diana Fernanda Reyes Marciales, Andrés Mauricio Velandia Moya**

| Escenarios | Responsable |
|---|---|
| QS-1 Performance, QS-2 Escalabilidad | Jeyson Steven Amado Aguillon |
| QS-3 Seguridad | Diana Fernanda Reyes Marciales |
| QS-4 Deployabilidad, QS-5 Integrabilidad, QS-6 Modificabilidad, base común, regresión cruzada y documento | Juan David Carranza Sánchez |

---

## 2. Sistema de software

**Keycloak** es un servidor de gestión de identidad y acceso de código abierto: inicio de sesión único, OIDC/SAML, federación de usuarios y consola de administración. La feature **Organizations** agrupa usuarios de un realm en organizaciones (miembros, dominios, invitaciones, atributos) y lleva la organización al *token*. Es la misma feature de las entregas 1 a 3; ahora se verifican sus **atributos de calidad**: cuánto aguanta, qué tan seguro es su login y cuánto cuesta desplegarlo, integrarlo y cambiarlo.

| Dato | Valor |
|---|---|
| Repositorio | https://github.com/keycloak/keycloak, rama `main` |
| Versión bajo prueba | commit [`d22c7c587818ecf3517c349e9efa199b24623bbe`](https://github.com/keycloak/keycloak/tree/d22c7c587818ecf3517c349e9efa199b24623bbe), `999.0.0-SNAPSHOT`, la misma de las entregas 1 a 3 |
| Imagen desplegada | `team-f/keycloak:999.0.0-SNAPSHOT-d22c7c58` (id `sha256:737499e3…`), construida por el equipo en la Entrega 2 desde ese commit y reutilizada sin cambios. QS-6 usa imágenes **derivadas** con un parche, nunca la base |
| Repositorio del equipo | https://github.com/amvm6837/team-f-sq-2026, rama `entregable-4`, carpeta `delivery4/` |

**Despliegue y frontera.**
```
 cliente ─▶ host :28080 ─▶ HAProxy 3.2 (único punto de entrada) ─▶ Keycloak × 1 (hasta 4) ─▶ PostgreSQL 17.6
                                                                        └─▶ Mailpit (SMTP externo)
```
- **HAProxy desde la base**, con una sola instancia detrás y chequeo activo de salud: al agregar réplicas (QS-4) no cambian ni la URL ni el estímulo de los demás escenarios.
- **Límites explícitos**: Keycloak 2 vCPU y 2 GB; PostgreSQL 2 vCPU y 1 GB. Sin límites, el resultado dependería del portátil de cada uno.
- **Datos**: realm `team-f` generado por un script y versionado: 1.000 usuarios con contraseña conocida y 100 organizaciones de 10 miembros, con el atributo `plan`; cliente OIDC `sq-login`. Configuración de seguridad **por defecto** (es lo que mide QS-3).
- Los escenarios de ejecución son **caja negra** por el punto de entrada. Logs, `docker stats` y código solo se usan para **diagnosticar**.

---

## 3. Escenarios de atributos de calidad

Seis escenarios, uno por atributo: tres de **ejecución** (QS-1 a QS-3) y tres de **diseño** (QS-4 a QS-6). Todos los umbrales se aprobaron el 12-dic-2026, antes de la primera corrida.

| ID | Atributo | Tipo | Riesgo que lo justifica |
|---|---|---|---|
| QS-1 | Performance | Ejecución | Todas las aplicaciones dependen del login. Keycloak gasta la mayor parte de la CPU en el hash de la contraseña (`perf_recommendations.adoc:25`) |
| QS-2 | Escalabilidad | Ejecución | El pico de inicio de jornada llega junto, y cada login consume CPU: la guía pide 1 vCPU por cada 15 logins/s (`perf_recommendations.adoc:23`) |
| QS-3 | Seguridad | Ejecución | Una cuenta tomada abre todas las aplicaciones, y la detección de fuerza bruta **viene desactivada** (`brute-force.adoc:16`) |
| QS-4 | Deployabilidad | Diseño | Si Keycloak se cae al desplegar, nadie puede entrar a ninguna aplicación |
| QS-5 | Integrabilidad | Diseño | Cada aplicación nueva repite la integración; los *claims* de organización quedaron como riesgo residual en la Entrega 3 |
| QS-6 | Modificabilidad | Diseño | Defecto abierto: un nombre de 256 caracteres da un 500 genérico (D3:H-2, D2:H-1); solo la base de datos impone el límite |

### 3.1 Escenarios de ejecución

| Elemento | QS-1 · Performance | QS-2 · Escalabilidad | QS-3 · Seguridad |
|---|---|---|---|
| **Fuente** | 20 miembros de organizaciones, concurrentes | 200 miembros de organizaciones, concurrentes | Un atacante externo, sin autenticar, que conoce un nombre de usuario válido |
| **Estímulo** | Uso normal: 20 % login con contraseña, 60 % renovación de *token*, 20 % `userinfo`; 1 s de pausa entre peticiones; 60 s | La misma mezcla de QS-1, en un pico de 60 s | 100 intentos de login sobre esa cuenta con un diccionario, uno cada 1,5 s; la contraseña correcta está en la posición 50 |
| **Artefacto** | El sistema desplegado, por su punto de entrada (endpoints OIDC del realm `team-f`) | Igual que QS-1 | El endpoint de *token* del realm `team-f`, por el punto de entrada |
| **Entorno** | Operación normal: 1 instancia de Keycloak con 2 vCPU y 2 GB, 1.000 usuarios y 100 organizaciones, después del calentamiento | Operación pico; mismo despliegue y datos que QS-1 | Operación normal, configuración de seguridad por defecto del realm y contador de fallos en cero |
| **Respuesta** | Las peticiones se procesan y cada miembro recibe su respuesta correcta | Las peticiones del pico se procesan sin degradar el servicio | El sistema detecta la serie de fallos y deja de aceptar intentos sobre la cuenta, incluso con la contraseña correcta |
| **Medida de la respuesta** | **p95 < 250 ms** y **errores de servidor < 0,1 %**. Fuente: SLO de ejemplo de Keycloak (`keycloak-service-level-indicators.adoc:59-67`). **[Suposición]**: se aplican a 60 s medidos en el cliente (la guía habla de 30 días medidos en el servidor) | Los mismos umbrales y fuente; según la guía, los SLO no dependen de la carga (`…-indicators.adoc:45`). Misma **[Suposición]** | **0 logins exitosos** del atacante en los 100 intentos. Fuente: **[Suposición]**; la posición 50 supera los 30 fallos que Keycloak usa por defecto cuando la protección está activa (`brute-force.adoc:86-88`) |

### 3.2 Escenarios de diseño

| Elemento | QS-4 · Deployabilidad | QS-5 · Integrabilidad | QS-6 · Modificabilidad |
|---|---|---|---|
| **Fuente** | Un operador del equipo | El equipo de una aplicación nueva, "Portal B2B" | Un desarrollador del equipo que conoce el módulo Organizations |
| **Estímulo** | Desplegar un cambio de configuración que exige reiniciar Keycloak: activar métricas | Integrar la aplicación por OIDC; su contrato exige en el *ID token* el alias, el id y el atributo `plan` de la organización | Cambio correctivo: rechazar con un mensaje claro los nombres de organización de más de 255 caracteres |
| **Artefacto** | El despliegue de Keycloak (Compose y configuración) | La interfaz de integración: clientes, *scopes* y *mappers* del realm | El código de Keycloak que valida organizaciones, y sus pruebas |
| **Entorno** | Sistema en operación, con un cliente que inicia sesión cada 500 ms desde 10 s antes del cambio | Tiempo de integración, sistema en operación y otro cliente ya integrado (`sq-login`) | Tiempo de desarrollo, sobre una copia del código en `d22c7c58` |
| **Respuesta** | El cambio queda activo y el servicio sigue respondiendo durante el despliegue | La aplicación autentica a un miembro y recibe los tres datos; los clientes existentes siguen igual | Se implementa, prueba y despliega; crear y editar con 256 caracteres dan 400 con mensaje, y con 255 se aceptan |
| **Medida de la respuesta** | **0 logins fallidos** durante el despliegue, **1 comando** y **≤ 5 min**. Fuente del 0: Keycloak define la actualización progresiva como *zero downtime* (`update-compatibility.adoc:26`). **[Suposición]**: 1 comando y 5 min | **3 de 3 datos**, **0 archivos** de Keycloak modificados, **0 reinicios**, **≤ 3 objetos** de configuración y **0 cambios** en el *token* de `sq-login`. Fuente: **[Suposición]** | **≤ 2 archivos de producción en 1 módulo Maven**, **0 pruebas existentes modificadas** y **4 de 4 casos** correctos (crear y editar, con 255 y 256). Fuente: **[Suposición]** |

### 3.3 Variaciones

Una variación cambia **un** elemento y hereda los otros cinco, umbral incluido. Cada una se fijó por escrito **antes** de ejecutarla.

| ID | Elemento que cambia | Nuevo valor | Por qué |
|---|---|---|---|
| QS-1v | Entorno | 10.000 usuarios en el realm | ¿Crece la demanda con los datos? |
| QS-2b | Fuente | **400** miembros concurrentes | QS-2 pasó en la máquina de referencia; regla del equipo: si pasa, buscar la carga que lo haga fallar |
| QS-3v | Estímulo | 30 fallos, pausa de 65 s y luego la contraseña correcta | Medir cuánto frena la táctica, no solo si frena |
| QS-6b | Estímulo | Cambio perfectivo: agregar a la organización un dato opcional `contactEmail` (≤ 255) | El ensayo 1 pasó; un campo nuevo es la otra clase frecuente de cambio |

---

## 4. Diseño de las pruebas

| | Modelo del estímulo | Enfoque | Generador (fuente, estímulo) | Dónde se aplica | Cómo se reproduce el entorno | Instrumento y regla de veredicto |
|---|---|---|---|---|---|---|
| **QS-1** | Carga **cerrada**: 20 usuarios virtuales, ciclo de 5 peticiones (1 login, 3 renovaciones, 1 `userinfo`) desfasado entre usuarios | *Load-driven* | k6 1.3.0, `quality/qs-1/load.js` | `http://lb:8080/realms/team-f/protocol/openid-connect/*` | `down -v` + `up --wait`, chequeo `base/verificar.js` (12 comprobaciones) y **30 s de calentamiento no medido** [Suposición] | `thresholds` de k6. PASS si la **mediana de 3 repeticiones** [Suposición] cumple p95 y errores (5xx o sin respuesta) |
| **QS-2** | El mismo, con 200 (QS-2b: 400) usuarios | *Load-driven* para el veredicto; *limit-seeking* (200–600) para el *knee point* | El mismo script; solo cambia la población | Igual | Igual. Además se muestrean `docker stats`, `cpu.stat` y el log de HAProxy para diagnosticar | Igual. Si k6 se satura, la corrida no vale |
| **QS-3** | Modelo de **ataque** (abajo) | Explotación de debilidades | Script propio `quality/qs-3/ataque.py` (100 contraseñas, nunca a menos de 1,1 s de la respuesta anterior, para no activar otra regla) | `POST …/openid-connect/token`, *password grant* | `down -v` + `up --wait`; **control previo**: la contraseña correcta entra (si no, INCONCLUSO); se vuelve a desplegar; se guarda la configuración real del realm | **Exploit = 200 con `access_token`**. PASS si 0 en cada repetición |
| **QS-4** | Cambio de **configuración del despliegue** que exige reinicio | Basado en cambios, con un cliente observador | `quality/qs-4/correr.sh` aplica el cambio; `observador.py` inicia una sesión cada 500 ms, a su hora aunque la anterior siga esperando | El despliegue (Compose) | Datos nuevos en cada repetición; el observador debe llevar 10 s sin fallos antes del cambio (si no, INCONCLUSO) | Logins fallidos, comandos y duración. La indisponibilidad **es** la respuesta medida: cuenta como FAIL. Umbral 0 en **cada** repetición |
| **QS-5** | **Integración de un elemento nuevo**, con su contrato escrito antes | Basado en cambios | `quality/qs-5/integrar.py` integra la aplicación por la API de administración | Clientes, *scopes* y *mappers* del realm | Sistema recién desplegado | Exportación del realm antes/después (objetos cambiados); *token* de `sq-login` antes/después, sin los *claims* que cambian siempre |
| **QS-6** | Cambio **correctivo** (QS-6b: **perfectivo**) en el código | Basado en cambios (ensayo de modificación) | Parche en `experiments/qs-6/`, compilado en una **imagen derivada**; el código del repositorio no se toca | El código y sus pruebas | Copia limpia de `d22c7c58` para cada ensayo | Archivos, módulos y pruebas tocados, contados sobre el parche; 4 casos por la API (k6) y la suite de la Entrega 3 |

**Modelo de ataque de QS-3.** Activo: las cuentas de los miembros. Atacante: externo, sin autenticar, con acceso HTTP al punto de entrada y un usuario válido. Caso de abuso: probar un diccionario sobre una sola cuenta. Debilidad: **CWE-307** (sin límite de intentos de autenticación; STRIDE: *spoofing*). El ritmo de 1,5 s es deliberado: por debajo de 1 s actúa otra regla (*Quick Login Check*) y se mediría otra cosa. Las herramientas (ZAP *baseline* 2.16.1 y Trivy 0.58.1) dan **candidatos**, no veredictos; cada candidato se clasifica con un exploit propio (Anexo C).

**Hipótesis escritas antes de correr** (no son resultados): QS-2 FAIL por CPU (200 usuarios ≈ 40 logins/s; la guía predice ≈ 30 con 2 vCPU); QS-3 FAIL en el intento 50; QS-4 FAIL (una sola instancia); QS-5 abierta (el *mapper* vive en un *scope* compartido); QS-6 podía tocar más de un módulo.

**Validez de las mediciones.**
- **Datos reiniciados** antes de cada repetición (`docker compose down -v` y `up -d --wait`, ≈ 50 s).
- **Calentamiento no medido** en QS-1 y QS-2.
- **≥ 3 repeticiones** en QS-1 a QS-4; se reportan las tres y la mediana. En QS-5 y QS-6 el ensayo de cambio es determinista: en su lugar, la tabla completa de medidas.
- **Una medición a la vez**, y todas las cifras de "antes" y "después" en una sola **máquina de referencia**: 32 CPU y 43,6 GiB para Docker, Docker 29.8.2, Windows 11. Cada corrida guarda su `entorno.txt` (commit, límites, imágenes con su id, *overlays* activos y otros contenedores encendidos).
- **El instrumento se comprobó**: con el umbral forzado a 1 ms, k6 sale con FAIL; con un despliegue que no arranca, con INCONCLUSO.

---

## 5. Implementación y ejecución

**Herramientas** (versión fijada por *tag* y *digest*): Docker Compose; Keycloak `999.0.0-SNAPSHOT`; HAProxy 3.2.26; PostgreSQL 17.6; Mailpit 1.33.1; **k6 1.3.0**; **OWASP ZAP 2.16.1**; **Trivy 0.58.1**; Python 3.12 para los scripts de QS-3, QS-4 y QS-5; la suite de la Entrega 3 (pytest + Selenium) como regresión funcional.

**Comandos.** Todo desde `delivery4/`. Cada script sale con **0 PASS · 1 FAIL · 3 INCONCLUSO** y guarda su carpeta en `results/`.
```bash
docker compose up -d --wait                                   # desplegar: un solo comando (≈ 50 s)
bash quality/qs-1/correr.sh qs-1 base                         # QS-1, 3 repeticiones
bash quality/qs-1/correr.sh qs-2 base                         # QS-2;  VUS=400 … qs-2b-400-base para QS-2b
bash quality/qs-3/correr.sh base                              # QS-3;  "bloqueo" y "bloqueo variacion" con la táctica
bash quality/qs-4/correr.sh base                              # QS-4;  "replicas" y "replicas qs-4-log-json" con la táctica
python quality/qs-5/integrar.py portal-b2b guia results/qs-5/<fecha>
bash experiments/qs-6/construir.sh ensayo-1                   # QS-6: imagen derivada; luego k6 run qs-6/limites-nombre.js
bash scripts/regresion.sh                                     # suite de la Entrega 3
bash scripts/regresion-cruzada.sh <fila> [overlays…]          # matriz de §6.2: los seis escenarios y la suite
```
Una **táctica de despliegue es un *overlay***, nunca una edición de la base: `docker compose -f docker-compose.yml -f deploy/overlays/qs-N-x.yml up -d --wait`. Así se prueba sola, se combina con las otras y se revierte quitando un `-f`.

### 5.1 Resultados de los escenarios de ejecución (máquina de referencia)

| Escenario | Configuración | p95 de 3 corridas (ms) | Mediana | Errores | Pet./s | Veredicto | Evidencia |
|---|---|---|---|---|---|---|---|
| QS-1 (20) | Base, 2 vCPU | 28,8 · 30,8 · 28,5 | 28,8 | 0 % | 19,8 | **PASS** | [corrida](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/qs-1/20261215-135223-cruzada-base) |
| QS-2 (200) | Base, 2 vCPU | 21,7 · 18,6 · 19,8 | 19,8 | 0 % | 198,4 | **PASS** | [corrida](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/qs-2/20261215-140008-cruzada-base) |
| **QS-2b (400)** | **Base, 2 vCPU** | 1.085,9 · 1.024,7 · 917,9 | **1.024,7** | 0 % | 324,8 | **FAIL** | [corrida](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/qs-2/20261215-203304-qs-2b-400-base) |
| **QS-2b (400)** | **Táctica, 4 vCPU** | 19,1 · 20,8 · 19,6 | **19,6** | 0 % | 397,2 | **PASS** | [corrida](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/qs-2/20261215-204055-qs-2b-400-cpu4) |

- **QS-1** cumple con margen: p95 por operación de 37,5 ms (login), 8,7 ms (renovación) y 3,2 ms (`userinfo`). Keycloak usa ≈ 0,25 CPU. **QS-1v** (10.000 usuarios, medida en desarrollo): p95 41,5 ms frente a 43,8 ms con 1.000; la demanda no crece con los datos del realm (Anexo B).
- **QS-2** pasa en la máquina de referencia, aunque **falló en la de desarrollo** (12 CPU: p95 1.708 ms, Anexo B). Por eso se fijó QS-2b. El *knee point* de 2 vCPU está **entre 200 y 300 usuarios**; con 4 vCPU, más allá de 600 (Anexo A).

| QS-3 | Rep. 1 | Rep. 2 | Rep. 3 | Veredicto | Evidencia |
|---|---|---|---|---|---|
| Base (`bruteForceProtected=false`) | 1 login (intento 50, 200 con *token*) | 1 (#50) | 1 (#50) | **FAIL** | [corrida](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/qs-3/20261215-140739-base-ataque) |
| Táctica: bloqueo temporal | 0; el #50 recibe 400 `invalid_grant` | 0 | 0 | **PASS** | [corrida](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/qs-3/20261215-150045-bloqueo-ataque) |
| QS-3v: bloqueo, 30 fallos + 65 s + la correcta | 1 (#31) | 1 (#31) | 1 (#31) | **FAIL** | [corrida](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/qs-3/20261214-233156-bloqueo-variacion) ¹ |

¹ Máquina de Diana (4 CPU, 6 GB, misma imagen). Base y táctica dieron el mismo resultado allí y en la de referencia. En todas las repeticiones el control previo pasó y el intervalo real nunca bajó de 1,19 s.

**Seguridad: los hallazgos de las herramientas se confirman con un exploit** (detalle en el Anexo C).

| Hallazgo | Herramienta | Clasificación |
|---|---|---|
| Sin límite de intentos (CWE-307) | Propia, `ataque.py` | **Confirmado**: *token* en el intento 50, 3 de 3 |
| D3:X18, "Account is disabled" antes de pedir la contraseña (CWE-204) | Propia, `x18.py` | **Confirmado**: permite enumerar cuentas (§7.1, H-3) |
| 2 CVE HIGH en la imagen (glibc, Guava) | Trivy | **No confirmados**: no se encontró un camino desde el punto de entrada |
| Contenedor como root | Trivy `config` | **Falso positivo**: es el Dockerfile del experimento de QS-6, no el despliegue |
| 8 avisos de cabeceras (CSP, Permissions-Policy…) | ZAP *baseline* | **Endurecimiento, no explotable**. FAIL-NEW: 0, PASS: 59 |

### 5.2 Resultados de los escenarios de diseño (máquina de referencia)

**QS-4** · 3 repeticiones por configuración; umbral 0 fallos en **cada** una. 1 comando y ≤ 5 min se cumplieron en todas.

| Configuración | Cambio | Logins fallidos | Duración | Veredicto | Evidencia |
|---|---|---|---|---|---|
| Base, 1 instancia | Métricas | 30 · 31 · 31 | 18 s | **FAIL** | [corrida](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/qs-4/20261212-123057-base-qs-4-metricas) |
| Táctica v1 | Métricas | 0 · **1** · 0 | 80 s | **FAIL** | [corrida](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/qs-4/20261212-124045-replicas-qs-4-metricas) |
| **Táctica v2** | Métricas | 0 · 0 · 0 | 80 s | **PASS** | [corrida](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/qs-4/20261212-130147-replicas-qs-4-metricas) |
| **Táctica v2** | **Registros en JSON** (segundo cambio, misma clase) | 0 · 0 · 0 | 80 s | **PASS** | [corrida](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/qs-4/20261212-131044-replicas-qs-4-log-json) |

**QS-5** · Contratos escritos antes de integrar.

| Medida | Umbral | `portal-b2b`, vía de la guía de Keycloak | `facturacion`, *mapper* propio (táctica) |
|---|---|---|---|
| Datos del contrato | 3 de 3 | 3 de 3 | 3 de 3 |
| Archivos de Keycloak modificados · reinicios | 0 · 0 | 0 · 0 | 0 · 0 |
| Objetos creados o modificados | ≤ 3 | 2 | 2 |
| Cambios en el *token* de `sq-login` | 0 | **2** | 0 |
| **Veredicto** | | **FAIL** · [corrida](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/qs-5/20261212-132853-portal-b2b-guia) | **PASS** · [corrida](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/qs-5/20261212-133200-facturacion-propio) |

Sin tocar `sq-login`, su *claim* `organization` cambió de tipo: de `["org-001"]` a `{"org-001": {"plan": ["premium"], "id": "08099b66-…"}}`.

**QS-6** · Archivos, módulos y líneas se cuentan sobre el parche de cada ensayo.

| Medida | Umbral | Ensayo 1: regla en `name` | QS-6b: campo `contactEmail` | Táctica: `telefonoContacto` como atributo |
|---|---|---|---|---|
| Archivos de producción · módulos Maven | ≤ 2 · 1 | 1 · 1 | **9 · 5** | 0 · 0 |
| Pruebas existentes modificadas | 0 | 0 | **1** | 0 |
| Casos correctos | 4 de 4 | 4 de 4 | 4 de 4 (solo en una BD nueva) | 4 de 4 |
| Líneas agregadas (informativo) | — | 6 | 66 | 0 |
| **Veredicto** | | **PASS** · [corrida](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/qs-6/20261212-122227-ensayo-1) | **FAIL** · [corrida](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/qs-6/20261212-122826-ensayo-2-bd-nueva) | **PASS** · [corrida](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/qs-6/20261212-123049-tactica) |

La prueba afectada en QS-6b es `KeycloakModelUtilsTest.java`: implementa `OrganizationModel` y deja de compilar al agregarle métodos.

---

## 6. Tácticas y segunda verificación

### 6.1 Tabla de tácticas

| Escenario | Primer veredicto | Diagnóstico (decisión arquitectónica) | Táctica (categoría de Bass et al.; patrón) | Veredicto después | Costo |
|---|---|---|---|---|---|
| **QS-2b** | **FAIL**, p95 1.024,7 ms | **Una sola instancia con 2 vCPU** y un hash costoso a propósito (argon2): Keycloak frenado por su límite el 100 % de los periodos; PostgreSQL y k6 < 0,2 CPU. El login se encola (p95 ≈ 1,3 s) y arrastra a las demás operaciones | **Aumentar recursos** (performance: gestionar recursos). `qs-2-cpu4.yml`: 2 → 4 vCPU, nada más | **PASS**, 19,6 ms | El doble de CPU reservada; la memoria sigue en ≈ 0,7 GB. Tope de una máquina; sigue el punto único de falla |
| **QS-3** | **FAIL**, *token* en el intento 50 (3/3) | Configuración por defecto del realm, `bruteForceProtected=false` (`RealmManager.java:308`): Keycloak no cuenta ni frena los fallos | **Reaccionar a ataques: bloquear la cuenta** (bloqueo temporal; valores por defecto de Keycloak: 30 fallos, +60 s, máx. 15 min) | **PASS**, 0 logins (3/3) | El atacante puede **dejar fuera al dueño** 61 s, y repetirlo. Dos fallos con < 1 s de diferencia (doble clic) bloquean 61 s. **Frena, no impide** (QS-3v: FAIL) |
| **QS-4** | **FAIL**, 30–31 logins fallidos | **Una sola instancia**: activar métricas obliga a recrearla y nadie atiende ≈ 15 s (503) | **Despliegue gradual con comandos en un script** (deployabilidad: gestionar el pipeline); patrón ***rolling upgrade***: chequeo de compatibilidad, 2 instancias reemplazadas de a una, retiro con 10 s de gracia | **PASS**, 0 fallos, con otro cambio (registros en JSON) | Doble de memoria (≈ 0,6–0,7 GB por instancia) y una tercera durante el despliegue; despliegue de 18 a 80 s; caché en clúster y un script propio |
| **QS-5** | **FAIL**, 2 cambios en el *token* de otro cliente | El *mapper* vive en el *scope* `organization`, **único para todo el realm** y asignado a cada cliente: una interfaz compartida; adaptarla para uno la cambia para todos | **Limitar dependencias: encapsular** (integrabilidad). *Mapper* propio dentro de cada cliente; el compartido no se toca | **PASS**, con otra aplicación (`facturacion`) | 1–2 objetos más por aplicación; un cambio común se repite en todas |
| **QS-6b** | **FAIL**, 9 archivos en 5 módulos y 1 prueba rota | La organización está escrita **campo por campo en cada capa** (API, modelo, dos conversores, entidad, adaptador JPA, esquema, caché); ninguna deriva de otra | **Diferir el enlace** (modificabilidad): el dato se define en ejecución como **atributo** de la organización, mecanismo que Keycloak ya trae | **PASS**, 0 archivos, con otro campo (`telefonoContacto`) | Sin tipo ni validación propia (un correo mal escrito se acepta); nombre como texto, sin ayuda del compilador; un *mapper* de atributos los expone **todos** en el *token* |

QS-1 y QS-2 (200 usuarios) pasaron en la máquina de referencia y no tienen táctica propia; se repitieron con todas las tácticas (§6.2).

**Análisis de las tácticas.**
- **QS-2b: escalar hacia arriba ganó a escalar hacia afuera.** Con la misma CPU total, **2 réplicas de 2 vCPU** dieron p95 1.222 ms a 400 usuarios (FAIL, una corrida) frente a 19,6 ms con una instancia de 4 vCPU: la caché en clúster y las conexiones extra a la base cuestan. Las réplicas, en cambio, sí evitan los 503 del balanceador (H-1). Abaratar el hash se descartó: debilita las contraseñas guardadas (choque con QS-3).
- **QS-3: la táctica frena, no impide.** QS-3v muestra que un atacante paciente entra en el intento 31 tras esperar 65 s. La cuenta bloqueada responde **igual** que una contraseña mala, así que el atacante no sabe que lo bloquearon. Para impedir el ataque haría falta una táctica complementaria (segundo factor o límite por IP), fuera de esta entrega.
- **QS-4: la primera versión de la táctica falló.** Una repetición tuvo 1 login fallido: HAProxy daba por sana a una instancia recién creada **antes de su primer chequeo** (log: `UP` a las 18:00:58.066, login enviado a las .316, chequeo fallido a las .502). La versión 2 hace que la instancia nueva empiece fuera de servicio (`init-state down`). Como el fallo era esporádico, se revisaron los seis logs del balanceador: **ningún** login llegó a una instancia sin un chequeo correcto previo.
- **QS-5: el *mapper* propio tiene un límite.** Si la aplicación exige el *claim* con el nombre `organization`, el propio y el compartido escriben en el mismo lugar y Keycloak los mezcla (0 de 3 datos, [FAIL](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/qs-5/20261212-132955-portal-b2b-propio)). Ahí sirve un *scope* propio ([PASS](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/qs-5/20261212-133058-portal-b2b-scope), 3 objetos). Regla para el equipo: *mapper* propio con *claim* propio; *scope* propio solo si el nombre es obligatorio; nunca editar el compartido.
- **QS-6: la táctica candidata se descartó tras el diagnóstico.** Se había previsto "un único punto de validación", pero el ensayo 1 mostró que ya existe (crear y editar terminan en `OrganizationAdapter.setName`). La causa del FAIL es la cantidad de capas, y eso lo ataca diferir el enlace. Si el dato necesita validación, unicidad o lógica del servidor, hay que pagar los nueve archivos.

### 6.2 Regresión cruzada: cada táctica frente a los demás escenarios

Con cada táctica sola y con todas combinadas se repitieron los seis escenarios y la suite funcional de la Entrega 3 (57 casos; referencia: 56 PASS y el FAIL conocido T24), en la máquina de referencia. Cifras de QS-1 y QS-2: p95 mediana de 3 repeticiones.

| Táctica aplicada | QS-1 | QS-2 (200) | QS-3 | QS-4 | QS-5 | QS-6 | Suite D3 |
|---|---|---|---|---|---|---|---|
| Ninguna (base) | [PASS](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/qs-1/20261215-135223-cruzada-base) 28,8 | [PASS](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/qs-2/20261215-140008-cruzada-base) 19,8 | [FAIL](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/qs-3/20261215-140739-base-ataque) #50 | [FAIL](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/qs-4/20261212-123057-base-qs-4-metricas) | [FAIL](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/qs-5/20261212-132853-portal-b2b-guia) | [FAIL](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/qs-6/20261212-122826-ensayo-2-bd-nueva) (6b) | [Ref.](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/regresion/20261215-142124) |
| QS-2: 4 vCPU | [PASS](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/qs-1/20261215-142204-cruzada-qs-2) 29,4 | [PASS](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/qs-2/20261215-142937-cruzada-qs-2) 18,1 | [FAIL](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/qs-3/20261215-143713-base-ataque) #50 | [FAIL](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/qs-4/20261215-145018-base-qs-4-metricas) | [PASS](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/qs-5/20261215-145512-cruzada-qs-2) | [PASS](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/qs-6/20261215-145603-cruzada-qs-2) | [Ref.](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/regresion/20261215-145806) |
| QS-3: bloqueo | [PASS](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/qs-1/20261215-191007-cruzada-qs-3) 29,7 | [PASS](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/qs-2/20261215-191800-cruzada-qs-3) 20,8 | [PASS](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/qs-3/20261215-150045-bloqueo-ataque) 0 | [FAIL](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/qs-4/20261215-151400-base-qs-4-metricas) | [PASS](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/qs-5/20261215-151907-cruzada-qs-3) | [PASS](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/qs-6/20261215-152004-cruzada-qs-3) | [Ref.](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/regresion/20261215-192647) |
| QS-4: réplicas | [PASS](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/qs-1/20261215-152219-cruzada-qs-4) **33,4** | [PASS](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/qs-2/20261215-153127-cruzada-qs-4) 21,4 | [FAIL](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/qs-3/20261215-154012-base-ataque) #50 | [PASS](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/qs-4/20261215-155433-replicas-qs-4-metricas) 0 | [PASS](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/qs-5/20261215-160325-cruzada-qs-4) | [PASS](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/qs-6/20261215-160427-cruzada-qs-4) | [Ref.](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/regresion/20261215-192832) |
| **Todas** | [PASS](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/qs-1/20261215-192924-cruzada-todas) **34,8** | [PASS](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/qs-2/20261215-193744-cruzada-todas) 21,8 | [PASS](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/qs-3/20261215-161002-bloqueo-ataque) 0 | [PASS](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/qs-4/20261215-162527-replicas-qs-4-metricas) 0 | [PASS](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/qs-5/20261215-163421-cruzada-todas) | [PASS](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/qs-6/20261215-163533-cruzada-todas) | [Ref.](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/regresion/20261215-194658) |

"Ref." = igual a la referencia (56 PASS, FAIL T24). Las celdas de QS-4, QS-5 y QS-6 de la fila base son de la misma máquina, del 12-dic; las demás, del 15-dic. En QS-5 y QS-6, "repetir" es comprobar que el cambio ya hecho sigue funcionando y que sus medidas no cambian; no se rehace el ensayo. Las tácticas de QS-5 y QS-6 no tienen fila: son configuración por cliente creada en ejecución y atributos con la imagen sin cambios, así que el sistema desplegado es idéntico a la base.

**Lectura de la matriz.**
- **Ninguna táctica cambia un PASS a FAIL.** Los FAIL de la matriz son de escenarios medidos sin su propia táctica (QS-3 y QS-4) y salen igual que en la base.
- **Réplicas × performance:** el p95 de QS-1 sube de 28,8 a 33,4 ms (rangos sin solapar: 28,5–30,8 frente a 32,5–33,7). Es el costo de la caché en clúster; está lejos del umbral.
- **Réplicas × fuerza bruta:** la hipótesis era que, si las instancias no compartían el contador de fallos, cada una vería ≈ 25 y el atacante entraría. Con 2 réplicas y el bloqueo, QS-3 da PASS 3/3: **el contador se comparte**. La hipótesis era falsa.
- **Costo del hash × contraseñas guardadas:** QS-3 no lo detectaría, porque ataca en línea; se evaluó por análisis y por eso se descartó esa táctica.

---

## 7. Hallazgos y limitaciones

### 7.1 Hallazgos

| ID | Hallazgo | Cómo se reproduce | Evidencia |
|---|---|---|---|
| **H-1** | **El chequeo de salud del balanceador agrava la saturación.** Con una sola instancia saturada, Keycloak tarda más de 1 s en responder el chequeo; HAProxy la saca y responde **503 a todo** hasta que vuelve a pasar | QS-2 con 600 usuarios y 2 vCPU: 24 % de errores, 22 salidas de la instancia, 4.945 respuestas 503. Con 2 réplicas a 400 usuarios: 0 % de errores | [`lb.log`](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/qs-2/20261215-201538-knee-point-ref-base-600), [réplicas](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/qs-2/20261215-163834-lb-400-replicas) |
| **H-2** | **La guía de Keycloak rompe a los clientes existentes.** Editar el *mapper* de organización como indica `mapping-organization-claims.adoc:28` cambia el tipo del *claim* `organization` para **todos** los clientes, y les entrega todos los atributos de la organización, incluso los futuros | QS-5, vía de la guía | [corrida](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/qs-5/20261212-132853-portal-b2b-guia) |
| **H-3** | **Enumeración de cuentas (D3:X18 confirmado, CWE-204).** Sin contraseña, el miembro gestionado de una organización deshabilitada recibe 400 y "Account is disabled"; un usuario inexistente o habilitado recibe la página de contraseña | `quality/qs-3/x18.py` | [corrida](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/qs-3/20261215-103121-herramientas) |
| **H-4** | **Una columna nueva no se crea al redesplegar una compilación propia.** QS-6b sobre una BD existente: el servidor arranca sano y responde 500, y las 57 pruebas de la Entrega 3 fallan. Keycloak solo busca migraciones si cambia su versión (`QuarkusJpaConnectionProviderFactory.java:280`) y la imagen derivada conserva `999.0.0-SNAPSHOT` | QS-6b sobre la BD del ensayo anterior | [corrida](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/qs-6/20261212-122537-ensayo-2-bd-existente) |
| — | **Costos de la táctica de QS-3 que no esperábamos.** El bloqueo activa también *Quick Login Check*: dos fallos a menos de 1 s (doble clic) dejan fuera al usuario 61 s | Sondas de costo, una corrida | [con bloqueo](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/qs-3/costo-con-bloqueo) |
| — | **D3:H-2 sigue abierto y también ocurre al editar** (256 caracteres → 500). El ensayo 1 de QS-6 lo corrige con 6 líneas en un archivo, en una imagen derivada; no se propuso al proyecto | QS-6, ensayo 1 | [corrida](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/qs-6/20261212-122227-ensayo-1) |

H-4 afecta a compilaciones propias con el mismo número de versión; **no** demuestra un defecto al actualizar entre versiones publicadas.

### 7.2 Conclusiones que no valdrían en producción

| Conclusión de esta entrega | Por qué no vale en producción |
|---|---|
| Las cifras de QS-1 y QS-2 (p95 de 20–30 ms; 2 vCPU aguantan ≈ 62–65 logins/s) | **El veredicto depende del hardware**: QS-2 a 200 usuarios falla en una máquina de 12 CPU y pasa en una de 32, con el mismo límite de 2 vCPU (un límite en vCPU no iguala núcleos de distinta velocidad). Además, generador y sistema comparten máquina y no hay red: las cifras **comparan configuraciones**, no prometen capacidad |
| Los SLO se cumplen | Se aplicaron a 60 s medidos en el cliente; la guía los define sobre 30 días medidos en el servidor |
| La demanda no crece con los datos (QS-1v) | Solo creció el realm: los miembros de organizaciones siguen siendo 1.000, y todos los usuarios de prueba comparten hash y sal |
| QS-3 pasa con el bloqueo | Solo dice que **este** ataque no funcionó: no cubre una contraseña contra muchas cuentas, un ataque distribuido desde muchas IP ni el robo de la base de contraseñas. Y el bloqueo frena, no impide (QS-3v) |
| El despliegue progresivo no corta el servicio (QS-4) | El observador hace 2 logins/s: demuestra continuidad, no capacidad. Solo cubre cambios de configuración que acepte `update-compatibility check`; no cambios de versión, de BD ni del balanceador, que sigue siendo punto único de falla. Con 2 instancias y 100 conexiones cada una, PostgreSQL (100 en total) **podría agotarse** bajo carga |
| Integrar no exige tocar Keycloak (QS-5) | Las aplicaciones son contratos verificados por un script, con *direct grant* y un usuario de una sola organización |
| Agregar una regla cuesta 1 archivo; un campo, 9 (QS-6) | Un ensayo por cambio, hecho por la misma persona con asistencia de IA: la huella es contable, no estadística, y el tiempo no es comparable. Cubre la API (la consola sumaría archivos) y no se corrió la suite propia de Keycloak |

### 7.3 Observaciones de la verificación

- **Un PASS obligó a buscar el límite.** QS-2 dio FAIL en desarrollo y PASS en la máquina de referencia. En lugar de mover el umbral, se fijó la variación QS-2b (400 usuarios) antes de correrla; falló y la táctica la corrigió.
- **Hubo fallos del instrumento, no del sistema, y se marcaron INCONCLUSO**: QS-1 y QS-2 con el bloqueo (el chequeo previo exigía la fuerza bruta desactivada), la suite tras un despliegue recién terminado (primera petición > 5 s) y una corrida de QS-3 sin el *overlay*. Se corrigieron y se repitieron; las carpetas INCONCLUSO se conservan.
- **Dos errores de medición se corrigieron antes de reportar**: en QS-5, comparar listas sin ordenar contaba 9 objetos en vez de 3 (falso FAIL; se repitieron los cuatro ensayos); en QS-3, la sonda de X18 no reenviaba las cookies de la sesión de login.
- En la máquina de referencia corrían otros contenedores ajenos al proyecto; `entorno.txt` los lista en cada corrida. Keycloak tenía sus límites de CPU y nunca se frenó en las corridas que pasaron.

---

## Anexo A. *Knee point* de QS-2 (máquina de referencia)

Una corrida por población. "Frenada" = porcentaje de periodos en que el límite de CPU detuvo a Keycloak.

| Usuarios | 2 vCPU: p95 (ms) | Errores | Logins/s | CPU frenada | 4 vCPU: p95 (ms) | Errores | Logins/s | CPU frenada |
|---|---|---|---|---|---|---|---|---|
| 200 | 18,4 | 0 % | 39,7 | 3 % | 17,9 | 0 % | 39,7 | 0 % |
| 300 | 898,8 | 0 % | 53,7 | 76 % | 18,2 | 0 % | 59,6 | 0 % |
| 400 | 1.107,7 | 0 % | 61,8 | 100 % | 19,7 | 0 % | 79,4 | 1 % |
| 600 | 3.168,6 | **24,0 %** | 106,0 | 98 % | 23,1 | 0 % | 118,2 | 21 % |

Tablas con CPU media y carpetas: [2 vCPU](https://github.com/amvm6837/team-f-sq-2026/blob/entregable-4/delivery4/results/qs-2/knee-point-ref-base.txt), [4 vCPU](https://github.com/amvm6837/team-f-sq-2026/blob/entregable-4/delivery4/results/qs-2/knee-point-ref-cpu4.txt). Con errores (600 usuarios, 2 vCPU), un usuario que pierde su sesión solo puede volver a entrar: la mezcla deja de ser 20/60/20 y los logins/s suben.

**Diagnóstico de QS-2b con 2 vCPU**: Keycloak 191–196 % de CPU (100 % = 1 CPU), frenado el 100 % de los periodos; PostgreSQL y k6 < 20 % cada uno, sin frenar. La guía (1 vCPU por cada 15 logins/s) predice ≈ 30 logins/s con 2 vCPU; la máquina de referencia satura en ≈ 62–65 y la de desarrollo en ≈ 30: el modelo de la guía acierta la forma, no la cifra.

---

## Anexo B. Corridas de desarrollo (máquina de Jeyson)

12 CPU y 15 GB para Docker, con otra construcción de la imagen (`sha256:b2eeb3a9…`, misma versión declarada). **No son las cifras del documento**; se incluyen porque explican la variación QS-2b y la limitación de hardware (§7.2).

| Escenario | Configuración | p95 de 3 corridas (ms) | Mediana | Errores | Veredicto | Evidencia |
|---|---|---|---|---|---|---|
| QS-1 | Base, 1.000 usuarios | 35,6 · 43,8 · 47,1 | 43,8 | 0 % | PASS | [corrida](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/qs-1/20261214-091102-base) |
| QS-1v | 10.000 usuarios | 43,1 · 41,2 · 41,5 | 41,5 | 0 % | PASS | [corrida](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/qs-1/20261214-092009-usuarios-10000) |
| QS-2 (200) | Base, 2 vCPU | 1.821,6 · 1.708,0 · 1.484,3 | 1.708,0 | 0 % | **FAIL** | [corrida](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/qs-2/20261214-094440-base) |
| QS-2 (200) | 4 vCPU | 31,5 · 32,5 · 33,2 | 32,5 | 0 % | PASS | [corrida](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/qs-2/20261214-095642-cpu4) |

*Knee point* de desarrollo: con 2 vCPU, entre 100 (31,2 ms) y 200 usuarios (1.873 ms); a 400, 44 % de errores con 503 del balanceador (H-1). Con 4 vCPU, entre 200 (32,0 ms) y 400 (816,3 ms). Es la misma forma que en la máquina de referencia, desplazada.

---

## Anexo C. Triage de herramientas de seguridad (QS-3)

Corrida sobre la base, sin táctica: [evidencia](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/qs-3/20261215-103121-herramientas).

| Hallazgo | Herramienta | ¿Exploit reproducible? | Clasificación | Razón |
|---|---|---|---|---|
| Sin límite de intentos (CWE-307) | Propia (`ataque.py`) | **Sí**: *token* en el intento 50, 3/3 | **Confirmado** | Es QS-3; lo corrige la táctica |
| D3:X18, "Account is disabled" antes de la contraseña (CWE-204) | Propia (`x18.py`) | **Sí**: sin contraseña, el gestionado de una organización deshabilitada recibe 400 y el mensaje; el inexistente y el habilitado reciben 200 y la página de contraseña | **Confirmado** | Permite enumerar cuentas; fuera del umbral de QS-3 |
| CVE-2026-136270, glibc (HIGH; corregido en 2.34-290.el9_9.2) | Trivy `image` | No intentado | **No confirmado** | Escalamiento en programas setuid; Keycloak no corre así. Se corrige actualizando la imagen base |
| CVE-2026-102554, Guava 33.6.0 (HIGH, deserialización) | Trivy `image` | No intentado | **No confirmado** | No se encontró cómo hacer llegar datos a esa deserialización desde el punto de entrada |
| AVD-DS-0002, contenedor como root (HIGH) | Trivy `config` | No aplica | **Falso positivo para QS-3** | Es el Dockerfile del experimento de QS-6, no el despliegue |
| 8 avisos (CSP, Permissions-Policy, aislamiento contra Spectre, comentarios, *timestamps*…) | ZAP *baseline* | No | **Endurecimiento, no explotable** | Faltan cabeceras recomendadas; FAIL-NEW: 0, PASS: 59 |

Los dos CVE se reportan como **no confirmados**, no como descartados: no se investigaron a fondo.

**Sondas de costo del bloqueo** (una corrida de cada una: [sin táctica](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/qs-3/costo-sin-bloqueo), [con táctica](https://github.com/amvm6837/team-f-sq-2026/tree/entregable-4/delivery4/results/qs-3/costo-con-bloqueo)):

| Sonda | Sin táctica | Con táctica |
|---|---|---|
| El dueño, tras 30 fallos del atacante | Entra de inmediato | **Fuera 61 s** |
| Usuario que falla 3 veces (cada 3 s) y acierta | Entra | Entra |
| Reintento rápido (2 fallos a 0,3 s) y acierta | Entra de inmediato | **Fuera 61 s** |
