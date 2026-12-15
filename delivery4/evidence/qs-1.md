# QS-1 · Performance — evidencia

Especificación: [`REQ-01-jeyson.md`](../requirements/REQ-01-jeyson.md), HU-1. Responsable: Jeyson. Fecha: 2026-12-14.

**En una frase.** Con 20 usuarios concurrentes el sistema responde con p95 de 44 ms frente a un umbral de 250 ms y sin errores; con 10 veces más usuarios en el realm no cambia.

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

## Resultados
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

## Limitaciones
- Cifras de la máquina de Jeyson (12 CPU, 15 GB), con una construcción de la imagen distinta a la de D2 (id `sha256:b2eeb3a9…`). Las del documento final se miden en la máquina de Juan.
- El generador comparte máquina con el sistema.
- La variación solo hace crecer el realm: los miembros de organizaciones siguen siendo 1.000.
