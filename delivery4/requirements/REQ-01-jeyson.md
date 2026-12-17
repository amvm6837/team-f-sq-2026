# REQ-01 — Jeyson · Performance y escalabilidad

Las dos historias comparten el mismo script de carga; entre una y otra **solo cambia la población**. Por eso van con la misma persona.

Archivos propios: `quality/qs-1/` (el script, que también usa QS-2), `results/qs-1/`, `results/qs-2/`, `evidence/qs-1.md`, `evidence/qs-2.md` y `deploy/overlays/qs-2-*.yml`.

---

## HU-1 · Performance (QS-1)
**Como** miembro de una organización, **quiero** iniciar sesión y renovar mi sesión sin esperas perceptibles en un día normal, **para** entrar a mis aplicaciones sin que el servidor de identidad me frene.

**Riesgo.** Todas las aplicaciones dependen de este paso. Keycloak gasta la mayor parte de la CPU en el hash de la contraseña (`perf_recommendations.adoc:25`).

| Elemento | QS-1 |
|---|---|
| **Fuente** | 20 miembros de organizaciones, concurrentes |
| **Estímulo** | Peticiones de uso normal: 20 % login con contraseña, 60 % renovación de *token*, 20 % `userinfo`; 1 s de pausa entre peticiones; 60 s |
| **Artefacto** | El sistema desplegado, por su punto de entrada (endpoints OIDC del realm `team-f`) |
| **Entorno** | Operación normal: 1 instancia de Keycloak con 2 vCPU y 2 GB, 1.000 usuarios y 100 organizaciones, después del calentamiento |
| **Respuesta** | Las peticiones se procesan y cada miembro recibe su respuesta correcta |
| **Medida de la respuesta** | **p95 < 250 ms** y **errores de servidor < 0,1 %**. Fuente: SLO de ejemplo de Keycloak, `keycloak-service-level-indicators.adoc:59-67`. **[Suposición]**: se aplican a una corrida de 60 s medida en el cliente (la guía habla de 30 días medidos en el servidor) |

**Diseño de la prueba**
- Modelo de estímulo: carga cerrada. Enfoque: *load-driven*. Instrumento: k6, con los umbrales en `thresholds`.
- Calentamiento no medido: cada usuario virtual inicia sesión de forma escalonada y guarda su *token*. Si no, los logins simultáneos del arranque falsean la medida.
- Se reportan p95 por operación, errores y peticiones por segundo. El veredicto usa el p95 global.

**Tareas**
- [x] Aprobar o ajustar la mezcla y el umbral antes de correr. *(12-dic)*
- [x] Script de carga con población, duración y umbrales. *(14-dic)*
- [x] 3 corridas con datos reiniciados; la mediana es la línea base. *(14-dic)*
- [x] Variación: 10.000 usuarios en el realm, con los otros cinco elementos iguales. ¿La demanda crece con los datos? Los datos se generan con `python scripts/generar-realm.py 10000 <carpeta>` y un overlay que monte esa carpeta en `/opt/keycloak/data/import` (arranque ≈ 60 s).

---

## HU-2 · Escalabilidad (QS-2)
**Como** responsable de la plataforma, **quiero** que el sistema absorba el pico de inicio de jornada, **para** que todas las organizaciones puedan entrar a la vez.

**Riesgo.** Los logins del pico llegan juntos y cada uno consume CPU. La guía pide 1 vCPU por cada 15 logins/s (`perf_recommendations.adoc:23`).

| Elemento | QS-2 |
|---|---|
| **Fuente** | 200 miembros de organizaciones, concurrentes |
| **Estímulo** | La misma mezcla de QS-1 (20 % login, 60 % renovación, 20 % `userinfo`; 1 s de pausa), en un pico de 60 s |
| **Artefacto** | El sistema desplegado, por su punto de entrada (endpoints OIDC del realm `team-f`) |
| **Entorno** | Operación pico: 1 instancia de Keycloak con 2 vCPU y 2 GB, 1.000 usuarios y 100 organizaciones, después del calentamiento |
| **Respuesta** | Las peticiones del pico se procesan sin degradar el servicio |
| **Medida de la respuesta** | **p95 < 250 ms** y **errores de servidor < 0,1 %**, igual que en QS-1. Fuente: los mismos SLO, que según su nota no dependen de la carga (`keycloak-service-level-indicators.adoc:45`). **[Suposición]**: la misma de QS-1, aplicarlos a 60 s medidos en el cliente |

**Hipótesis (no es un resultado).** 200 usuarios con 1 s de pausa generan hasta ≈ 200 peticiones/s, es decir ≈ 40 logins/s. Con 2 vCPU la guía predice ≈ 30. Se espera FAIL por CPU.

**Diseño de la prueba**
- Enfoque: *load-driven* para el veredicto y *limit-seeking* para encontrar el knee point: 20, 50, 100, 200 y 400 usuarios (p95, errores, peticiones/s).
- Diagnóstico con `docker stats` durante la corrida: ¿quién está al límite, Keycloak, PostgreSQL o k6? Si es k6, la corrida no vale.

**Tácticas candidatas** (decide Jeyson, después del diagnóstico)

| Táctica | Categoría | Costo esperado | Cuidado |
|---|---|---|---|
| Subir a 4 vCPU | Gestionar recursos: aumentar recursos | Más CPU; el tope es una máquina | No depende de nadie: **empezar por aquí** |
| Réplicas tras el balanceador | Gestionar recursos: varias copias de cómputo (patrón: balanceador de carga) | Memoria, conexiones a la BD, caché distribuida | Reutilizar el overlay de QS-4 |
| Bajar el costo del hash | Controlar la demanda de recursos | **Debilita las contraseñas guardadas** | Solo con acuerdo de Diana |

**Tareas**
- [x] Tabla del knee point y veredicto de QS-2 (3 corridas). *(14-dic)*
- [x] Diagnóstico con evidencia de consumo. *(14-dic)*
- [x] Táctica en `deploy/overlays/qs-2-<tactica>.yml`; repetir QS-2 con el mismo estímulo y umbral, y luego QS-1. *(14-dic)*
- [x] `evidence/qs-1.md` y `evidence/qs-2.md`. *(14-dic; actualizados el 15-dic con las cifras de la máquina de referencia)*
- [x] Repetir en la máquina de referencia (REQ-04) y, como QS-2 pasó allí, variación QS-2b de 400 usuarios: FAIL → táctica → PASS. *(15-dic, Juan)*

**Limitación que hay que declarar.** El generador comparte máquina con el sistema. Las cifras sirven para comparar configuraciones, no para prometer capacidad en producción.

## Bitácora

### 2026-12-14 — Entorno y prueba

**Máquina.** La de Jeyson: 12 CPU y 15 GB para Docker, Docker 29.9.3, sin otros contenedores encendidos. **Las cifras de esta bitácora son de desarrollo**: las del PDF se miden en la máquina de Juan con los mismos comandos.

**Imagen.** La etiqueta `team-f/keycloak:999.0.0-SNAPSHOT-d22c7c58` de esta máquina tiene id `sha256:b2eeb3a9a217…`, no el `sha256:737499e34b31…` de D2, D3 y la máquina de Juan. Es otra construcción (creada el 4-dic) que reporta la misma versión. No se verificó que salga del mismo commit. Hay que repetir en la máquina de Juan antes de citar cifras.

**Base en una segunda máquina (criterio pendiente de REQ-00).** `docker compose up -d --wait` y `base/verificar.js` pasaron antes de cada corrida, con la salvedad de la imagen.

**Comandos.**
```bash
bash quality/qs-1/correr.sh qs-1 base                                        # QS-1, 3 repeticiones
bash quality/qs-1/correr.sh qs-2 base                                        # QS-2, 3 repeticiones
bash quality/qs-1/knee-point.sh base                                            # 20, 50, 100, 200 y 400 usuarios
bash quality/qs-1/correr.sh qs-2 cpu4 deploy/overlays/qs-2-cpu4.yml          # con la táctica
```

**Decisiones fijadas antes de la primera corrida.** Calentamiento de 30 s no medido **[Suposición]**: cada usuario inicia sesión de forma escalonada en los primeros 20 s y después sigue la mezcla. El veredicto sale de la mediana de 3 repeticiones **[Suposición]**. Error de servidor = 5xx o sin respuesta. Una respuesta incorrecta que no sea del servidor invalida la corrida.

**El instrumento se comprobó.** Con el umbral forzado a 1 ms sale con 1 (FAIL); con un despliegue que no arranca, con 3 (INCONCLUSO). La mezcla medida fue 20/60/20.

### 2026-12-14 — QS-1: PASS

| Población del realm | p95 de 3 corridas (ms) | Mediana | Errores | Pet./s | p95 login / renovación / `userinfo` (medianas, ms) | Carpeta en `results/qs-1/` |
|---|---|---|---|---|---|---|
| 1.000 usuarios (línea base) | 35,6 · 43,8 · 47,1 | **43,8** | 0 % | 19,7 | 49,7 / 11,6 / 3,7 | `20261214-091102-base` |
| 10.000 usuarios (variación) | 43,1 · 41,2 · 41,5 | **41,5** | 0 % | 19,7 | 61,0 / 11,3 / 3,6 | `20261214-092009-usuarios-10000` |

**Hallazgos**
- Cumple con margen amplio: p95 ≈ 44 ms frente a un umbral de 250 ms.
- **La demanda no creció con los datos.** Con 10 veces más usuarios, el p95 global y la CPU de Keycloak quedaron igual. El p95 de login varió de 49,7 a 61,0 ms, dentro de lo que ya varía entre corridas de la base (43 a 65 ms). Los miembros de organizaciones siguen siendo 1.000 (D-10): esto no dice nada sobre crecer en miembros.
- Keycloak apenas toca su límite: frenado en 1–2 % de los periodos de CPU.

### 2026-12-14 — QS-2: FAIL en la base

| Corrida | p95 (ms) | Errores | Pet./s | Logins/s | p95 login / renovación / `userinfo` (ms) |
|---|---|---|---|---|---|
| 1 | 1821,6 | 0 % | 144,8 | 28,8 | 2102,7 / 292,0 / 287,6 |
| 2 | 1708,0 | 0 % | 153,2 | 30,4 | 1994,2 / 270,6 / 209,1 |
| 3 | 1484,3 | 0 % | 164,2 | 32,5 | 1716,5 / 100,1 / 96,6 |
| **Mediana** | **1708,0** | **0 %** | 153,2 | 30,4 | 1994,2 / 270,6 / 209,1 |

Carpeta: `results/qs-2/20261214-094440-base`. **Veredicto: FAIL** por tiempo de respuesta, no por errores.

**Knee point (una corrida por población).**

| Usuarios | p95 (ms) | Errores | Pet./s | Logins/s | CPU media Keycloak | CPU media k6 |
|---|---|---|---|---|---|---|
| 20 | 45,1 | 0 % | 19,7 | 4,0 | 36 % | 3 % |
| 50 | 30,9 | 0 % | 49,5 | 9,9 | 54 % | 5 % |
| 100 | 31,2 | 0 % | 99,0 | 19,8 | 104 % | 9 % |
| 200 | 1873,3 | 0 % | 144,4 | 28,8 | 188 % | 14 % |
| 400 | 4824,4 | **44,4 %** | 154,8 | 82,6 | 197 % | 13 % |

(100 % = 1 CPU. Carpetas `results/qs-2/*-knee-point-base-*`; tabla en `knee-point-base.txt`.)

**Diagnóstico**
- **El cuello de botella es la CPU de Keycloak.** A 200 usuarios usa casi todas sus 2 vCPU y está frenado por su límite en 95–100 % de los periodos. PostgreSQL usa ≈ 0,15 CPU y nunca se frena; k6 usa ≈ 0,14 CPU. La corrida es válida.
- La decisión que lo explica: **una sola instancia con 2 vCPU** y un hash de contraseña costoso a propósito (argon2). El login es lo que se encola (p95 ≈ 2 s); renovación y `userinfo` comparten la CPU y también empeoran.
- La hipótesis se cumplió: la guía predice ≈ 30 logins/s con 2 vCPU y se midieron 28,8–32,5 saturado, con ≈ 40 de demanda nominal.
- Carga cerrada: al responder más lento, los 200 usuarios generan ≈ 153 pet./s en vez de ≈ 200.
- El knee point está **entre 100 y 200 usuarios**. No se midieron puntos intermedios.

**Hallazgo aparte: a 400 usuarios el balanceador convierte la saturación en errores.** En `results/qs-2/20261214-095314-knee-point-base-lb-400` (repetición de 400 usuarios para guardar el log) el p95 fue 4555,6 ms y los errores 41,2 %. `lb.log` muestra 4.431 respuestas **503** y **12 veces** `keycloak/kc1 is DOWN, reason: Layer7 timeout, check duration: 1000ms`. Keycloak saturado tarda más de 1 s en responder el chequeo de salud, HAProxy saca la única instancia y rechaza todo hasta que vuelve a pasar. Con una sola instancia, el chequeo no protege: agrava. La configuración es de la base (REQ-00) y no se cambió: **queda para decidir con Juan**.

**Límite del instrumento a 400.** Un usuario virtual que pierde su sesión solo puede volver a iniciarla, así que con errores la mezcla deja de ser 20/60/20 (los logins/s suben a 76–83). No afecta las corridas sin errores.

### 2026-12-14 — QS-2: táctica de 4 vCPU → PASS

**Táctica.** *Aumentar recursos* (Bass et al., performance: gestionar recursos). `deploy/overlays/qs-2-cpu4.yml` cambia solo el límite de Keycloak de 2 a 4 vCPU. Elegida por Jeyson sobre réplicas y sobre abaratar el hash (esto último debilita las contraseñas guardadas).

Mismo estímulo, entorno y umbral. Carpeta: `results/qs-2/20261214-095642-cpu4`.

| | 2 vCPU (antes) | 4 vCPU (después) |
|---|---|---|
| p95 global, 3 corridas (ms) | 1821,6 · 1708,0 · 1484,3 | 31,5 · 32,5 · 33,2 |
| **p95 mediana** | **1708,0 (FAIL)** | **32,5 (PASS)** |
| Errores | 0 % | 0 % |
| Pet./s · logins/s | 153,2 · 30,4 | 197,9 · 39,6 |
| p95 login (mediana) | 1994,2 ms | 40,3 ms |
| Periodos frenados | 95–100 % | 1 % |

**Knee point con la táctica** (`results/qs-2/knee-point-cpu4.txt`):

| Usuarios | p95 (ms) | Errores | Pet./s | Logins/s | CPU media Keycloak |
|---|---|---|---|---|---|
| 100 | 28,2 | 0 % | 99,0 | 19,8 | 91 % |
| 200 | 32,0 | 0 % | 198,1 | 39,6 | 172 % |
| 400 | **816,3 (FAIL)** | 0 % | 328,1 | 65,6 | 397 % |

**Hallazgos**
- El knee point pasa de 100–200 a **200–400 usuarios**. La táctica resuelve el pico especificado, no un pico del doble.
- A 400 usuarios el límite sigue siendo la CPU de Keycloak (frenado en 100 %): ≈ 65,6 logins/s con 4 vCPU.
- A 400 usuarios ya no hubo ninguna instancia `DOWN` ni errores. El problema del chequeo de salud no está corregido: solo aparece más lejos.

**Costo.** El doble de CPU reservada para Keycloak (la memoria usada siguió en ≈ 0,7 GB). El tope es una sola máquina y sigue habiendo un punto único de falla.

**Regresión con la táctica**
- QS-1: **PASS**, p95 mediana 38,3 ms frente a 43,8 (`results/qs-1/20261214-101300-cpu4`). La diferencia es pequeña frente a la variación entre corridas.
- Suite funcional de D3: **igual a su referencia**, 56 PASS y el FAIL conocido T24 (`results/regresion/20261214-102220`).
- **Pendiente** *(resuelto el 15-dic en la matriz de REQ-04)*: QS-3 (aún sin prueba) y QS-4, QS-5, QS-6 con esta táctica; son de REQ-04. Aviso para REQ-04: `quality/qs-4/correr.sh` no acepta un overlay adicional de base.

**Limitaciones.** El generador comparte máquina con el sistema (por eso se midió su CPU): las cifras comparan configuraciones, no prometen capacidad. Corridas de 60 s medidas en el cliente, no 30 días en el servidor. El knee point tiene una sola corrida por punto. Todos los usuarios de prueba comparten sal y contraseña.

**Fallo propio durante la sesión.** El primer intento del knee point no corrió: se redirigió la salida a una carpeta que no existía. No dejó resultados; se relanzó.

### 2026-12-15 — Máquina de referencia (Juan, en nombre de Jeyson)
- **QS-1: PASS**, p95 28,8 ms (`results/qs-1/20261215-135223-cruzada-base`).
- **QS-2 a 200 usuarios: PASS** con 2 vCPU, p95 19,8 ms (`results/qs-2/20261215-140008-cruzada-base`). Keycloak usa 1,17 CPU y casi no se frena: los núcleos de esta máquina rinden ≈ el doble. El FAIL de desarrollo no se reproduce.
- Knee point (`results/qs-2/knee-point-ref-base.txt`): quiebre de 2 vCPU entre 200 y 300 usuarios; a 600, el balanceador vuelve a responder 503.
- **Variación QS-2b, 400 usuarios** (fijada antes de correrla, en la bitácora de REQ-04): **FAIL** con 2 vCPU (1.024,7 ms) y **PASS** con 4 vCPU (19,6 ms). Misma táctica y mismo diagnóstico que en desarrollo.
- Réplicas (2 × 2 vCPU) a 400 usuarios: 1.222 ms, FAIL. Confirma con datos el descarte de las réplicas.
- Detalle: [`evidence/qs-2.md`](../evidence/qs-2.md). Revisado y aprobado por Jeyson.
