# QS-2 · Escalabilidad — evidencia

Especificación: [`REQ-01-jeyson.md`](../requirements/REQ-01-jeyson.md), HU-2. Responsable: Jeyson. Fecha: 2026-12-14.

**En una frase.** Con 200 usuarios a la vez, 2 vCPU no alcanzan (p95 de 1,7 s); con 4 vCPU el p95 baja a 33 ms, a cambio del doble de CPU reservada.

## Escenario
| Elemento | QS-2 |
|---|---|
| **Fuente** | 200 miembros de organizaciones, concurrentes |
| **Estímulo** | La mezcla de QS-1 (20 % login, 60 % renovación, 20 % `userinfo`; 1 s de pausa), en un pico de 60 s |
| **Artefacto** | El sistema desplegado, por su punto de entrada (endpoints OIDC del realm `team-f`) |
| **Entorno** | Operación pico: 1 instancia de Keycloak con 2 vCPU y 2 GB, 1.000 usuarios y 100 organizaciones, después del calentamiento |
| **Respuesta** | Las peticiones del pico se procesan sin degradar el servicio |
| **Medida de la respuesta** | p95 < 250 ms y errores de servidor < 0,1 %. Fuente: SLO de ejemplo de Keycloak, `keycloak-service-level-indicators.adoc:45,59-67`. **[Suposición]**: aplicados a 60 s medidos en el cliente |

## Diseño de la prueba
Mismo script que [QS-1](qs-1.md); solo cambia la población. *Load-driven* (3 repeticiones a 200 usuarios) para el veredicto y *limit-seeking* (20 a 400 usuarios, una corrida por punto) para el knee point. Durante cada corrida se muestrean `docker stats` y `cpu.stat` de Keycloak y PostgreSQL, y se guarda el log del balanceador (`lb.log`; las primeras corridas de la base no lo tienen).

## Cómo se ejecuta
```bash
bash quality/qs-1/correr.sh qs-2 base                                        # ≈ 8 min
bash quality/qs-1/knee-point.sh base                                            # ≈ 13 min
bash quality/qs-1/correr.sh qs-2 cpu4 deploy/overlays/qs-2-cpu4.yml
bash quality/qs-1/knee-point.sh cpu4 deploy/overlays/qs-2-cpu4.yml
```

## Resultados
| Configuración | p95 de 3 corridas (ms) | Mediana | Errores | Pet./s | Logins/s | Veredicto | Carpeta en `results/qs-2/` |
|---|---|---|---|---|---|---|---|
| Base, 2 vCPU | 1821,6 · 1708,0 · 1484,3 | 1708,0 | 0 % | 153,2 | 30,4 | **FAIL** | `20261214-094440-base` |
| Táctica, 4 vCPU | 31,5 · 32,5 · 33,2 | 32,5 | 0 % | 197,9 | 39,6 | **PASS** | `20261214-095642-cpu4` |

### Knee point
| Usuarios | 2 vCPU: p95 (ms) | errores | logins/s | 4 vCPU: p95 (ms) | errores | logins/s |
|---|---|---|---|---|---|---|
| 20 | 45,1 | 0 % | 4,0 | — | — | — |
| 50 | 30,9 | 0 % | 9,9 | — | — | — |
| 100 | 31,2 | 0 % | 19,8 | 28,2 | 0 % | 19,8 |
| 200 | 1873,3 | 0 % | 28,8 | 32,0 | 0 % | 39,6 |
| 400 | 4824,4 | 44,4 % | 82,6 | 816,3 | 0 % | 65,6 |

Tablas completas con CPU: `knee-point-base.txt` y `knee-point-cpu4.txt`.

## Diagnóstico
| A 200 usuarios, 2 vCPU | CPU media (100 % = 1 CPU) | Periodos frenados |
|---|---|---|
| Keycloak | 185–188 % | 95–100 % |
| PostgreSQL | 14–15 % | 0 % |
| k6 (generador) | 13–14 % | sin límite |

- El cuello de botella es la CPU de Keycloak: **una sola instancia con 2 vCPU** y un hash de contraseña (argon2) costoso a propósito. El login se encola y arrastra a las demás operaciones.
- Coincide con la guía (1 vCPU por cada 15 logins/s, `perf_recommendations.adoc:23`): predice ≈ 30 logins/s y se midieron 28,8–32,5.
- **A 400 usuarios la saturación se vuelve errores.** El chequeo de salud de HAProxy vence a 1 s, saca la única instancia (12 veces en la corrida) y responde 503 (4.431 respuestas): `20261214-095314-knee-point-base-lb-400/1/lb.log`.

## Táctica
**Aumentar recursos** (Bass et al., performance: gestionar recursos): `deploy/overlays/qs-2-cpu4.yml` sube Keycloak de 2 a 4 vCPU. Nada más cambia.

**Descartadas.** Réplicas: más piezas (caché distribuida, conexiones a la base) para sumar la misma CPU en la misma máquina; no se midió. Abaratar el hash: debilita las contraseñas guardadas.

**Costo**
- El doble de CPU reservada para Keycloak. La memoria usada no cambió (≈ 0,7 GB).
- No quita el punto único de falla y tiene tope en una máquina.
- Solo desplaza el knee point: a 400 usuarios vuelve a fallar (p95 816 ms).

## Regresión con la táctica activa
| Comprobación | Resultado | Carpeta |
|---|---|---|
| QS-1 | PASS, p95 38,3 ms (antes 43,8) | `results/qs-1/20261214-101300-cpu4` |
| Suite funcional de D3 | Igual a la referencia: 56 PASS, FAIL T24 | `results/regresion/20261214-102220` |
| QS-3, QS-4, QS-5, QS-6 | **Pendientes** (REQ-04) | — |

## Limitaciones
- Cifras de la máquina de Jeyson (12 CPU, 15 GB), con una construcción de la imagen distinta a la de D2 (id `sha256:b2eeb3a9…`). Las del documento final se miden en la máquina de Juan.
- El generador comparte máquina con el sistema: sirve para comparar configuraciones, no para prometer capacidad.
- El knee point tiene una corrida por punto y no hay puntos entre 100 y 200 ni entre 200 y 400.
- Con errores (400 usuarios, 2 vCPU), un usuario sin sesión solo puede volver a entrar y la mezcla deja de ser 20/60/20.
- El chequeo de salud de la base sigue igual: con suficiente carga volverá a sacar la única instancia.
