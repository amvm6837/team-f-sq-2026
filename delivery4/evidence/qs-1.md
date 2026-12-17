# QS-1 · Performance — evidencia

Especificación: [`REQ-01-jeyson.md`](../requirements/REQ-01-jeyson.md), HU-1. Responsable: Jeyson. Desarrollo: 2026-12-14 (máquina de Jeyson). Cifras del documento: 2026-12-15 (máquina de referencia; actualizado por Juan en nombre de Jeyson y aprobado por él).

**En una frase.** Con 20 usuarios concurrentes, el sistema responde con un p95 de 29 ms frente a un umbral de 250 ms, y sin errores. Con 10 veces más usuarios en el realm no cambia (variación medida en la máquina de Jeyson).

## Escenario
| Elemento | QS-1 |
|---|---|
| **Fuente** | 20 miembros de organizaciones, concurrentes |
| **Estímulo** | 20 % login con contraseña, 60 % renovación de *token*, 20 % `userinfo`; 1 s de pausa entre peticiones; 60 s |
| **Artefacto** | El sistema desplegado, por su punto de entrada (endpoints OIDC del realm `team-f`) |
| **Entorno** | Operación normal: 1 instancia de Keycloak con 2 vCPU y 2 GB, 1.000 usuarios y 100 organizaciones, después del calentamiento |
| **Respuesta** | Las peticiones se procesan y cada miembro recibe su respuesta correcta |
| **Medida de la respuesta** | p95 < 250 ms y errores de servidor < 0,1 %. Fuente: SLO de ejemplo de Keycloak, `keycloak-service-level-indicators.adoc:59-67`. **[Suposición]**: aplicados a 60 s medidos en el cliente |

## Diseño de la prueba
Carga cerrada con k6 1.3.0 (`quality/qs-1/load.js`), *load-driven*. Cada usuario virtual repite un ciclo de 5 peticiones (1 login, 3 renovaciones, 1 `userinfo`) desfasado respecto de los demás. Calentamiento de 30 s no medido **[Suposición]**. Cada repetición parte de datos nuevos y pasa antes `base/verificar.js`. Veredicto sobre la mediana de 3 repeticiones **[Suposición]**. Error de servidor = 5xx o sin respuesta.

## Cómo se ejecuta
```bash
bash quality/qs-1/correr.sh qs-1 base                                       # ≈ 8 min
python scripts/generar-realm.py 10000 quality/qs-1/realm-10000              # variación
USUARIOS=10000 bash quality/qs-1/correr.sh qs-1 usuarios-10000 deploy/overlays/qs-1-usuarios-10000.yml
```
Exit: 0 PASS · 1 FAIL · 3 INCONCLUSO.

## Resultados en la máquina de referencia (cifras del documento)
32 CPU y 43 GB para Docker, imagen `737499e34b31…`.

| Configuración | p95 de 3 corridas (ms) | Mediana | Errores | Pet./s | Veredicto | Carpeta en `results/qs-1/` |
|---|---|---|---|---|---|---|
| Base, 1.000 usuarios | 28,8 · 30,8 · 28,5 | 28,8 | 0 % | 19,8 | **PASS** | `20261215-135223-cruzada-base` |
| Con la táctica de QS-2 (4 vCPU) | 29,0 · 29,7 · 29,4 | 29,4 | 0 % | 20,0 | **PASS** | `20261215-142204-cruzada-qs-2` |

| p95 por operación, mediana (ms) | Base | 4 vCPU |
|---|---|---|
| Login | 37,5 | 35,8 |
| Renovación | 8,7 | 9,1 |
| `userinfo` | 3,2 | 3,3 |

Keycloak usa ≈ 0,25 CPU y su límite lo frena en ≈ 1 % de los periodos. Con las demás tácticas, QS-1 sigue en PASS: bloqueo 29,7 ms, réplicas 33,4 ms, todas 34,8 ms (matriz de [REQ-04](../requirements/REQ-04-regresion-cruzada.md)). El aumento con réplicas es el costo de la caché en clúster.

## Resultados de desarrollo (máquina de Jeyson, 14-dic)
| Configuración | p95 de 3 corridas (ms) | Mediana | Errores | Pet./s | Veredicto | Carpeta en `results/qs-1/` |
|---|---|---|---|---|---|---|
| Base, 1.000 usuarios | 35,6 · 43,8 · 47,1 | 43,8 | 0 % | 19,7 | **PASS** | `20261214-091102-base` |
| Variación: 10.000 usuarios | 43,1 · 41,2 · 41,5 | 41,5 | 0 % | 19,7 | **PASS** | `20261214-092009-usuarios-10000` |
| Con la táctica de QS-2 (4 vCPU) | 37,9 · 38,3 · 39,5 | 38,3 | 0 % | 19,8 | **PASS** | `20261214-101300-cpu4` |

| p95 por operación, mediana (ms) | Base | 10.000 usuarios | 4 vCPU |
|---|---|---|---|
| Login | 49,7 | 61,0 | 49,1 |
| Renovación | 11,6 | 11,3 | 9,8 |
| `userinfo` | 3,7 | 3,6 | 3,1 |

## Lectura
- La demanda no creció con el número de usuarios del realm: p95 global y CPU de Keycloak iguales. La diferencia en login está dentro de la variación entre corridas.
- El margen es amplio porque 4 logins/s están muy por debajo de lo que soportan 2 vCPU (≈ 30). El límite se busca en [QS-2](qs-2.md).
- No hubo FAIL, así que no hay táctica propia.
- La variación de 10.000 usuarios no se repitió en la máquina de referencia: en desarrollo no cambió nada, y la regla 3 apunta a la carga (QS-2), no a los datos.

## Limitaciones
- Las cifras de desarrollo y la variación de 10.000 usuarios son de la máquina de Jeyson (12 CPU, 15 GB), con otra construcción de la imagen (`sha256:b2eeb3a9…`). Las demás son de la máquina de referencia.
- El generador comparte máquina con el sistema.
- La variación solo hace crecer el realm: los miembros de organizaciones siguen siendo 1.000.
