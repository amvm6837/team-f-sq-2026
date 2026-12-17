# QS-2 · Escalabilidad — evidencia

Especificación: [`REQ-01-jeyson.md`](../requirements/REQ-01-jeyson.md), HU-2. Responsable: Jeyson. Desarrollo: 2026-12-14 (máquina de Jeyson). Cifras del documento: 2026-12-15 (máquina de referencia, la de Juan; actualizado por Juan en nombre de Jeyson y aprobado por él).

**En una frase.** En la máquina de referencia, 200 usuarios a la vez caben en 2 vCPU (p95 de 20 ms, PASS). Con 400 (variación QS-2b), 2 vCPU no alcanzan (p95 de 1,0 s, FAIL). Con 4 vCPU, el p95 baja a 20 ms, a cambio del doble de CPU reservada.

## Escenario
| Elemento | QS-2 |
|---|---|
| **Fuente** | 200 miembros de organizaciones, concurrentes |
| **Estímulo** | La mezcla de QS-1 (20 % login, 60 % renovación, 20 % `userinfo`; 1 s de pausa), en un pico de 60 s |
| **Artefacto** | El sistema desplegado, por su punto de entrada (endpoints OIDC del realm `team-f`) |
| **Entorno** | Operación pico: 1 instancia de Keycloak con 2 vCPU y 2 GB, 1.000 usuarios y 100 organizaciones, después del calentamiento |
| **Respuesta** | Las peticiones del pico se procesan sin degradar el servicio |
| **Medida de la respuesta** | p95 < 250 ms y errores de servidor < 0,1 %. Fuente: SLO de ejemplo de Keycloak, `keycloak-service-level-indicators.adoc:45,59-67`. **[Suposición]**: aplicados a 60 s medidos en el cliente |

**Variación QS-2b** (fijada el 15-dic, antes de ejecutarla, en la bitácora de [REQ-04](../requirements/REQ-04-regresion-cruzada.md)). Cambia solo la **Fuente**: **400** miembros de organizaciones, concurrentes. Hereda los otros cinco elementos, el umbral incluido. Por qué: QS-2 pasó en la máquina de referencia, y la regla 3 pide buscar la variación de carga que lo haga fallar. El knee point ubicó el quiebre de 2 vCPU entre 200 y 300 usuarios; a 400, la CPU de Keycloak ya está frenada el 100 % de los periodos.

## Diseño de la prueba
Mismo script que [QS-1](qs-1.md); solo cambia la población. *Load-driven* (3 repeticiones) para cada veredicto y *limit-seeking* (una corrida por punto) para el knee point. Durante cada corrida se muestrean `docker stats` y `cpu.stat` de Keycloak y PostgreSQL, y se guarda el log del balanceador (`lb.log`).

## Cómo se ejecuta
```bash
bash quality/qs-1/correr.sh qs-2 base                                                  # QS-2, ≈ 8 min
POBLACIONES="200 300 400 600" bash quality/qs-1/knee-point.sh ref-base                 # knee point, ≈ 12 min
VUS=400 bash quality/qs-1/correr.sh qs-2 qs-2b-400-base                                # QS-2b sin táctica
VUS=400 bash quality/qs-1/correr.sh qs-2 qs-2b-400-cpu4 deploy/overlays/qs-2-cpu4.yml  # QS-2b con la táctica
```

## Resultados (máquina de referencia: 32 CPU y 43 GB para Docker, imagen `737499e34b31…`)
| Escenario | Configuración | p95 de 3 corridas (ms) | Mediana | Errores | Pet./s | Logins/s | Veredicto | Carpeta en `results/qs-2/` |
|---|---|---|---|---|---|---|---|---|
| QS-2 (200) | 2 vCPU | 21,7 · 18,6 · 19,8 | 19,8 | 0 % | 198,4 | 39,7 | **PASS** | `20261215-140008-cruzada-base` |
| QS-2 (200) | 4 vCPU | 18,1 · 18,1 · 17,9 | 18,1 | 0 % | 198,6 | 39,7 | **PASS** | `20261215-142937-cruzada-qs-2` |
| **QS-2b (400)** | **2 vCPU** | 1085,9 · 1024,7 · 917,9 | **1024,7** | 0 % | 324,8 | 65,0 | **FAIL** | `20261215-203304-qs-2b-400-base` |
| **QS-2b (400)** | **4 vCPU (táctica)** | 19,1 · 20,8 · 19,6 | **19,6** | 0 % | 397,2 | 79,5 | **PASS** | `20261215-204055-qs-2b-400-cpu4` |

### Knee point (una corrida por punto)
| Usuarios | 2 vCPU: p95 (ms) | errores | logins/s | CPU frenada | 4 vCPU: p95 (ms) | errores | logins/s | CPU frenada |
|---|---|---|---|---|---|---|---|---|
| 200 | 18,4 | 0 % | 39,7 | 3 % | 17,9 | 0 % | 39,7 | 0 % |
| 300 | 898,8 | 0 % | 53,7 | 76 % | 18,2 | 0 % | 59,6 | 0 % |
| 400 | 1107,7 | 0 % | 61,8 | 100 % | 19,7 | 0 % | 79,4 | 1 % |
| 600 | 3168,6 | **24,0 %** | 106,0 | 98 % | 23,1 | 0 % | 118,2 | 21 % |

Tablas con CPU media y carpetas: `knee-point-ref-base.txt` y `knee-point-ref-cpu4.txt`.

## Diagnóstico
| QS-2b, 2 vCPU | CPU media (100 % = 1 CPU) | Periodos frenados |
|---|---|---|
| Keycloak | 191–196 % | 100 % |
| PostgreSQL y k6 | < 20 % cada uno | 0 % (k6 sin límite) |

- El cuello de botella es la CPU de Keycloak: **una sola instancia con 2 vCPU** y un hash de contraseña (argon2) costoso a propósito. El login se encola (p95 de login ≈ 1,3 s) y arrastra a las demás operaciones (renovación ≈ 400 ms).
- Con 2 vCPU, la máquina de referencia satura en ≈ 62–65 logins/s; la guía (1 vCPU por cada 15 logins/s, `perf_recommendations.adoc:23`) predice ≈ 30. Sus núcleos rinden ≈ el doble que los de la guía y los de la máquina de Jeyson (≈ 30, ver abajo): el modelo de la guía acierta la forma, no la cifra.
- **A 600 usuarios, la saturación se vuelve errores.** El chequeo de salud de HAProxy vence a 1 s y saca la única instancia (22 veces en la corrida), y el balanceador responde 4.945 veces con 503 (`20261215-201538-knee-point-ref-base-600/1/lb.log`). Es el mismo hallazgo que en la máquina de Jeyson a 400 usuarios.

## Táctica
**Aumentar recursos** (Bass et al., performance: gestionar recursos): `deploy/overlays/qs-2-cpu4.yml` sube Keycloak de 2 a 4 vCPU. Nada más cambia. Misma prueba, mismo estímulo, mismo entorno y mismo umbral: QS-2b pasa de FAIL (1.024,7 ms) a **PASS (19,6 ms)**.

**Descartadas**
- **Réplicas** (2 × 2 vCPU, overlay de QS-4). Medido a 400 usuarios: p95 1.222 ms, **FAIL** (una corrida, `20261215-163834-lb-400-replicas`), frente a 19,6 ms con una instancia de 4 vCPU. Con la misma CPU total rinde mucho peor (caché en clúster, conexiones a la base). Sí evita los 503: con dos instancias no hubo errores.
- **Abaratar el hash**: debilita las contraseñas guardadas (choque con QS-3).

**Costo**
- El doble de CPU reservada para Keycloak. La memoria usada no cambió (≈ 0,7 GB).
- No quita el punto único de falla y tiene el tope de una máquina.
- Desplaza el knee point: en la máquina de referencia, a 600 usuarios aún pasa (23,1 ms), pero ya está frenada el 21 % de los periodos.

## Regresión con la táctica activa
Fila "Táctica de QS-2" de la matriz de [REQ-04](../requirements/REQ-04-regresion-cruzada.md), en la máquina de referencia: QS-1 PASS (29,4 ms, antes 28,8), QS-5, QS-6 y la suite de D3 igual que su referencia. QS-3 y QS-4 dan FAIL igual que en la base, porque se miden sin su propia táctica. **Ningún PASS pasa a FAIL.** Con todas las tácticas juntas, QS-2 da PASS (21,8 ms).

## Desarrollo en la máquina de Jeyson (14-dic; no son las cifras del documento)
12 CPU y 15 GB para Docker, con otra construcción de la imagen (`sha256:b2eeb3a9…`). Allí QS-2 a 200 usuarios **falló** con 2 vCPU (mediana 1.708,0 ms, `20261214-094440-base`) y pasó con 4 vCPU (32,5 ms, `20261214-095642-cpu4`). El knee point estaba entre 100 y 200 usuarios (`knee-point-base.txt`, `knee-point-cpu4.txt`) y, a 400 usuarios con 2 vCPU, el balanceador ya respondía 503 (`20261214-095314-knee-point-base-lb-400`). Es la misma forma que en la máquina de referencia, desplazada: el umbral de 200 usuarios cae a un lado u otro del quiebre según el hardware.

## Limitaciones
- **El veredicto de QS-2 depende del hardware**: falla en una máquina de 12 CPU y pasa en una de 32, con los mismos límites de CPU del contenedor. Un límite en vCPU no iguala núcleos de distinta velocidad.
- El generador comparte máquina con el sistema: las cifras sirven para comparar configuraciones, no para prometer capacidad.
- El knee point tiene una corrida por punto y no hay puntos entre 200 y 300.
- Con errores (600 usuarios, 2 vCPU), un usuario sin sesión solo puede volver a entrar y la mezcla deja de ser 20/60/20.
- La comparación con réplicas a 400 usuarios es de una sola corrida.
- El chequeo de salud de la base no se cambió: con suficiente carga, sigue sacando la única instancia.
