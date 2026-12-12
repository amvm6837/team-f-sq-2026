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

## Choques que hay que mirar
- **Réplicas (QS-4) × fuerza bruta (QS-3)**: ¿el contador de fallos se comparte entre instancias, o el atacante gana intentos?
- **Límite por IP (QS-3) × pico (QS-2)**: k6 sale de una sola IP.
- **Costo del hash (QS-2) × contraseñas guardadas (QS-3)**: QS-3 no lo detecta, porque ataca en línea. Se evalúa por análisis.
- **Réplicas (QS-4) × performance (QS-1)**: costo de la caché distribuida y de más conexiones a la BD.

## Criterios de aceptación
- [ ] Matriz completa, sin celdas sin explicación.
- [ ] Cada cambio de PASS a FAIL tiene una decisión del equipo: aceptar el costo, ajustar la táctica o retirarla.

## Bitácora
