# REQ-04 — Regresión cruzada · Participan todos

## Objetivo
Mostrar qué cuesta cada táctica en los demás escenarios (PDF §3.4) y comprobar que las tácticas funcionan juntas.

## Tareas
1. En la máquina de referencia, una medición a la vez. Con cada táctica sola: repetir los otros cinco escenarios y la suite de D3.
2. Con todas las tácticas combinadas: repetir los seis y la suite de D3.
3. En QS-5 y QS-6, "repetir" es comprobar que el cambio ya hecho sigue funcionando y que sus medidas no cambian. No se rehace el ensayo, y así se declara en el documento.
4. Llenar la matriz. Cada celda enlaza su carpeta de `results/`.

| Táctica aplicada | QS-1 | QS-2 | QS-3 | QS-4 | QS-5 | QS-6 | Suite D3 |
|---|---|---|---|---|---|---|---|
| Ninguna (base) | | | | | | | |
| Táctica de QS-2 | | | | | | | |
| Táctica de QS-3 | | | | | | | |
| Táctica de QS-4 | | | | | | | |
| Táctica de QS-5 | | | | | | | |
| Táctica de QS-6 | | | | | | | |
| Todas | | | | | | | |

Se borran las filas de las tácticas que no se apliquen.

**Filas que se quitan, por análisis** *(propuesta del 15-dic; confirmar en equipo)*:
- **Táctica de QS-5**: es un *scope* o *mapper* por cliente que se crea en tiempo de ejecución; no cambia el despliegue y su medida ya comprueba que el *token* de `sq-login` no cambia.
- **Táctica de QS-6**: usa atributos con la imagen sin cambios; el sistema desplegado es idéntico a la base.

## Cómo se corre
Una fila por comando, en la máquina de Juan y sin otra medición a la vez (≈ 45 min por fila). La fila queda en `results/regresion-cruzada/<fecha>-<fila>.txt`.
```bash
ESCENARIOS="qs-1 qs-2 qs-3 suite" bash scripts/regresion-cruzada.sh base     # QS-4, 5 y 6 ya tienen su base en esta máquina (12-dic)
bash scripts/regresion-cruzada.sh qs-2 deploy/overlays/qs-2-cpu4.yml
bash scripts/regresion-cruzada.sh qs-3 deploy/overlays/qs-3-bloqueo.yml
bash scripts/regresion-cruzada.sh qs-4 deploy/overlays/qs-4-replicas.yml
bash scripts/regresion-cruzada.sh todas deploy/overlays/qs-2-cpu4.yml deploy/overlays/qs-3-bloqueo.yml deploy/overlays/qs-4-replicas.yml
# Chequeo de salud de HAProxy (hallazgo de QS-2 a 400 usuarios): ¿con réplicas siguen los DOWN y los 503? Ver lb.log
VUS=400 REPETICIONES=1 bash quality/qs-1/correr.sh qs-2 lb-400-replicas deploy/overlays/qs-4-replicas.yml
```
- En las filas `qs-4` y `todas`, QS-2 con réplicas mide además la táctica que Jeyson descartó sin medir (2 × 2 vCPU).
- **Hipótesis (no es un resultado)** para réplicas × bloqueo (fila `todas`, QS-3): si las instancias no comparten el contador, cada una ve ≈ 25 fallos, ninguna llega a 30 y el atacante entra en el intento 50 (FAIL). Diagnóstico: vista del clúster de Infinispan en los logs de Keycloak.

## Choques que hay que mirar
- **Réplicas (QS-4) × fuerza bruta (QS-3)**: ¿el contador de fallos se comparte entre instancias, o el atacante gana intentos?
- **Límite por IP (QS-3) × pico (QS-2)**: k6 sale de una sola IP.
- **Costo del hash (QS-2) × contraseñas guardadas (QS-3)**: QS-3 no lo detecta, porque ataca en línea. Se evalúa por análisis.
- **Réplicas (QS-4) × performance (QS-1)**: costo de la caché distribuida y de más conexiones a la BD.

## Criterios de aceptación
- [ ] Matriz completa, sin celdas sin explicación.
- [ ] Cada cambio de PASS a FAIL tiene una decisión del equipo: aceptar el costo, ajustar la táctica o retirarla.

## Bitácora
