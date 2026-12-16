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
| Ninguna (base) | [PASS](../results/qs-1/20261215-135223-cruzada-base/) 28,8 ms | [PASS](../results/qs-2/20261215-140008-cruzada-base/) 19,8 ms ⚠ | [FAIL](../results/qs-3/20261215-140739-base-ataque/) *token* en #50 | [FAIL](../results/qs-4/20261212-123057-base-qs-4-metricas/) (12-dic) | [FAIL](../results/qs-5/20261212-132853-portal-b2b-guia/) (12-dic) | [FAIL](../results/qs-6/20261212-122826-ensayo-2-bd-nueva/) QS-6b (12-dic) | [PASS](../results/regresion/20261215-142124/) |
| Táctica de QS-2 (4 vCPU) | [PASS](../results/qs-1/20261215-142204-cruzada-qs-2/) 29,4 ms | [PASS](../results/qs-2/20261215-142937-cruzada-qs-2/) 18,1 ms | [FAIL](../results/qs-3/20261215-143713-base-ataque/) #50 | [FAIL](../results/qs-4/20261215-145018-base-qs-4-metricas/) | [PASS](../results/qs-5/20261215-145512-cruzada-qs-2/) | [PASS](../results/qs-6/20261215-145603-cruzada-qs-2/) | [PASS](../results/regresion/20261215-145806/) |
| Táctica de QS-3 (bloqueo) | [PASS](../results/qs-1/20261215-191007-cruzada-qs-3/) 29,7 ms | [PASS](../results/qs-2/20261215-191800-cruzada-qs-3/) 20,8 ms | [PASS](../results/qs-3/20261215-150045-bloqueo-ataque/) 0 logins | [FAIL](../results/qs-4/20261215-151400-base-qs-4-metricas/) | [PASS](../results/qs-5/20261215-151907-cruzada-qs-3/) | [PASS](../results/qs-6/20261215-152004-cruzada-qs-3/) | [PASS](../results/regresion/20261215-192647/) |
| Táctica de QS-4 (réplicas) | [PASS](../results/qs-1/20261215-152219-cruzada-qs-4/) 33,4 ms | [PASS](../results/qs-2/20261215-153127-cruzada-qs-4/) 21,4 ms | [FAIL](../results/qs-3/20261215-154012-base-ataque/) #50 | [PASS](../results/qs-4/20261215-155433-replicas-qs-4-metricas/) 0 fallos | [PASS](../results/qs-5/20261215-160325-cruzada-qs-4/) | [PASS](../results/qs-6/20261215-160427-cruzada-qs-4/) | [PASS](../results/regresion/20261215-192832/) |
| Todas | [PASS](../results/qs-1/20261215-192924-cruzada-todas/) 34,8 ms | [PASS](../results/qs-2/20261215-193744-cruzada-todas/) 21,8 ms | [PASS](../results/qs-3/20261215-161002-bloqueo-ataque/) 0 logins | [PASS](../results/qs-4/20261215-162527-replicas-qs-4-metricas/) 0 fallos | [PASS](../results/qs-5/20261215-163421-cruzada-todas/) | [PASS](../results/qs-6/20261215-163533-cruzada-todas/) | [PASS](../results/regresion/20261215-194658/) |

Filas de QS-5 y QS-6 quitadas por análisis (ver abajo). Cifras: p95 mediana de 3 repeticiones. Las celdas de QS-4, QS-5 y QS-6 de la fila base son de la misma máquina, del 12-dic. Filas completas: `results/regresion-cruzada/`.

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
- [x] Matriz completa, sin celdas sin explicación. *(15-dic)*
- [x] Cada cambio de PASS a FAIL tiene una decisión del equipo: aceptar el costo, ajustar la táctica o retirarla. *(No hubo ninguno.)*

## Bitácora
- **2026-12-15** — Matriz medida en la máquina de Juan (32 CPU, 43 GB para Docker, imagen `737499e34b31…`), una medición a la vez. Commits `d26ebc8f` y `6c3c93f4`.
  - **Ninguna táctica cambia un PASS a FAIL.** Los FAIL que aparecen son de escenarios medidos sin su propia táctica (QS-3 y QS-4) y salen igual que en la base.
  - **⚠ QS-2 pasa en la base en esta máquina** (p95 19,8 ms; Keycloak usa en promedio 1,17 de sus 2 vCPU, sin saturarse). En la de Jeyson falló (1.708 ms). El "antes FAIL" de QS-2 no se reproduce en la máquina de referencia. **Decisión pendiente de Jeyson** (regla 3: reportar el PASS y buscar la variación de carga que falle; candidata: el knee point en esta máquina).
  - **Réplicas × bloqueo:** con 2 réplicas, QS-3 da PASS (0 logins en 3/3). El contador de fallos se comparte entre instancias; la hipótesis de que el atacante ganaría intentos era falsa.
  - **Réplicas × performance:** el p95 de QS-1 sube de 28,8 ms a 33,4 ms con réplicas (rangos sin solapar: 28,5–30,8 frente a 32,5–33,7). Es el costo esperado de la caché en clúster; muy lejos del umbral.
  - **Chequeo de salud de HAProxy** (hallazgo de QS-2): con réplicas y 400 usuarios, 0 % de errores y ningún 503 (`results/qs-2/20261215-163834-lb-400-replicas`), aunque el p95 es 1.222 ms (FAIL por tiempo). Con dos instancias, el chequeo ya no deja al balanceador sin servidores.
  - **Primera tanda con fallos del instrumento, no del sistema:** QS-1 y QS-2 con el bloqueo, INCONCLUSO porque `base/verificar.js` exigía la fuerza bruta desactivada; la suite, INCONCLUSO en 3 filas porque su primera petición pasó de 5 s justo tras el despliegue (repetida a mano: referencia). Corregido en `6c3c93f4` y repetidas esas celdas; las carpetas INCONCLUSO se conservan.
- **2026-12-15 · Variación QS-2b, fijada antes de ejecutarla** *(acordada con Juan; pendiente de que Jeyson la apruebe)*. QS-2 pasa a 200 usuarios en la máquina de referencia; el knee point (`results/qs-2/knee-point-ref-base.txt`, `knee-point-ref-cpu4.txt`) ubica el quiebre de 2 vCPU entre 200 y 300 usuarios.
  - Cambia solo la **Fuente**: **400** miembros de organizaciones, concurrentes. Heredan estímulo, artefacto, entorno, respuesta y medida: p95 < 250 ms y errores de servidor < 0,1 %, mismas fuentes y suposiciones de QS-2.
  - Por qué 400: con 2 vCPU la CPU de Keycloak ya está frenada el 100 % de los periodos, y es la misma población de la corrida con réplicas (`results/qs-2/20261215-163834-lb-400-replicas`).
  - **Hipótesis (no es un resultado):** base → FAIL; con `qs-2-cpu4.yml` → PASS.
  - Comandos: `VUS=400 bash quality/qs-1/correr.sh qs-2 qs-2b-400-base` y `VUS=400 bash quality/qs-1/correr.sh qs-2 qs-2b-400-cpu4 deploy/overlays/qs-2-cpu4.yml`.
  - **Resultado (15-dic): la hipótesis se cumplió.** Base, 2 vCPU: p95 1.085,9 · 1.024,7 · 917,9 ms → mediana **1.024,7 (FAIL)**, 0 % errores, Keycloak frenado el 100 % de los periodos (`results/qs-2/20261215-203304-qs-2b-400-base`). Con 4 vCPU: 19,1 · 20,8 · 19,6 ms → mediana **19,6 (PASS)**, 0 % errores, frenado 1–2 % (`results/qs-2/20261215-204055-qs-2b-400-cpu4`). Con la misma carga, 2 réplicas de 2 vCPU dieron 1.222 ms (FAIL, una corrida).
