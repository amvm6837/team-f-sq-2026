# Base común (REQ-00) — evidencia

Corrida de referencia: `../results/base/20261212-112252/` (despliegue, chequeo y entorno) y `../results/regresion/20261212-112346/`.
Máquina: la de Juan (32 CPU y 43,6 GiB para Docker). Keycloak limitado a 2 vCPU y 2 GB; PostgreSQL, a 2 vCPU y 1 GB.

## Frontera
```
 host :28080 ─▶ HAProxy (lb:8080) ─▶ Keycloak × 1 (hasta 4) ─▶ PostgreSQL
                                            └─▶ Mailpit (SMTP externo), host :28025
```

## Qué se comprobó
| Comprobación | Resultado | Evidencia |
|---|---|---|
| Despliegue desde cero con un comando | 49 s | `results/base/…/despliegue.log` |
| 1.000 usuarios, 100 organizaciones, 10 miembros en `org-001`, fuerza bruta sin proteger, login, *token* con organización, renovación, `userinfo` | 12 de 12 | `results/base/…/verificar.log` |
| Suite de D3 a través de HAProxy | Igual a la referencia: 56 PASS, FAIL T24 | `results/regresion/…/veredictos.txt` |

Además se probó a mano, **sin guardar la salida**:
- Dos réplicas: HAProxy reparte entre ambas (32 y 29 peticiones) y, 4 s después de detener una, 6 de 6 peticiones responden 200. No mide qué pasa durante esos 4 s: eso es QS-4.
- 10.000 usuarios: arranque en 59 s y chequeo correcto.
- ZAP *baseline* se ejecuta y deja su informe.
- El chequeo falla si se espera otro número de usuarios, y `regresion.sh` sale con 3 (INCONCLUSO) si el sistema está apagado.

## Limitaciones
- **Solo se ha desplegado en una máquina.**
- En la máquina de referencia corren otros 19 contenedores ajenos al proyecto. Antes de medir las cifras del PDF conviene apagarlos; `entorno.txt` deja constancia de cuáles había.
- Los usuarios comparten el mismo hash y la misma sal: sirve para medir carga, no para evaluar el almacenamiento de contraseñas.
