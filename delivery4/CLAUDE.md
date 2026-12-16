# CLAUDE.md — Delivery 4 (Verificación no funcional a nivel de sistema) · Equipo F · Software Quality 2026-II

## Contexto
- **Entrega final: viernes 18-dic-2026, antes de 23:59**, PDF `team-F-p4` por Classroom (lo sube una sola persona).
- Referencias obligatorias (leerlas antes de tocar nada):
  - `docs/[SQ_2026ii] - Laboratory 4.pdf`: el **modelo a imitar**. Escenario → modelo de estímulo → prueba → veredicto → diagnóstico → táctica → **misma** prueba otra vez → regresión de los demás escenarios.
  - `docs/[SQ_2026ii] - Project Delivery 4.pdf`: secciones 3.1–3.4 y documento de 7 secciones (§4.1).
- Sistema bajo prueba: Keycloak `999.0.0-SNAPSHOT` (`main@d22c7c58`), imagen `team-f/keycloak:999.0.0-SNAPSHOT-d22c7c58` construida en D2. Feature: **Organizations** y la autenticación de sus miembros.
- Antecedentes: `../delivery1/evidence/`, `../delivery2/evidence/`, `../delivery3/evidence/`. Los ID de defectos se repiten entre entregas: citar siempre con prefijo (`D2:H-1`, `D3:H-2`).

## Regla de los seis elementos (obligatoria, sin excepciones)
**NO puede existir un escenario sin sus seis elementos escritos de forma explícita**, en una tabla con estas seis filas y en este orden:

| Elemento | Qué debe decir | En la prueba es |
|---|---|---|
| **Fuente** | Quién o qué genera el estímulo | El generador: usuarios virtuales, atacante, operador, desarrollador |
| **Estímulo** | El evento que llega, cuantificado | Lo que hace el generador: peticiones, ataque, cambio |
| **Artefacto** | La parte del sistema estimulada | Dónde se aplica: punto de entrada, despliegue, código |
| **Entorno** | Las condiciones en que llega | Precondiciones que se reproducen antes de cada corrida |
| **Respuesta** | Lo que el sistema debe hacer | Lo que se observa |
| **Medida de la respuesta** | Cantidad + **umbral** + **fuente del umbral** | El instrumento y la regla de veredicto |

- Si falta uno, está vacío, dice "N/A" o "por definir", o va fundido con otro: **no es un escenario**. No se diseña, no se ejecuta, no se reporta y no entra al PDF. Primero se completa.
- Vale igual para escenarios nuevos, variaciones y propuestas. Una variación dice qué elemento cambia y hereda los otros cinco.
- El umbral se fija **antes** de la primera corrida y no se mueve después. Si lo define el equipo, se marca **[Suposición]**.

## Los seis escenarios
Son exactamente seis: 3 de ejecución y 3 de diseño (el enunciado pide ≥ 2 y ≥ 2). Uno por atributo.

| ID | Atributo | Tipo | Responsable | Especificación |
|---|---|---|---|---|
| QS-1 | Performance | Ejecución | Jeyson | `requirements/REQ-01-jeyson.md` |
| QS-2 | Escalabilidad | Ejecución | Jeyson | `requirements/REQ-01-jeyson.md` |
| QS-3 | Seguridad | Ejecución | Diana | `requirements/REQ-02-diana.md` |
| QS-4 | Deployabilidad | Diseño | Juan | `requirements/REQ-03-juan.md` |
| QS-5 | Integrabilidad | Diseño | Juan | `requirements/REQ-03-juan.md` |
| QS-6 | Modificabilidad | Diseño | Juan | `requirements/REQ-03-juan.md` |

## Reglas
1. **No tocar** `../keycloak/`, `../delivery1/`, `../delivery2/` ni `../delivery3/`. Lo que sirva se copia aquí o se monta en solo lectura. Los cambios de código de Keycloak (QS-6) van como parche en `experiments/qs-6/` y se prueban en una **imagen derivada**, como en `../delivery3/experiments/e1.2/`.
2. **Nada se reporta sin haberse ejecutado.** Toda cifra cita una carpeta de `results/`. **Un FAIL esperado es una hipótesis, no un hallazgo, hasta que la corrida lo muestre.**
3. **El veredicto sale de la medida contra el umbral**, con exit code real. Si un escenario pasa, se reporta que pasó y se busca una variación (más carga, más datos) que lo haga fallar.
4. **Sistema no disponible o entorno mal reproducido → INCONCLUSO**, nunca FAIL. Excepción: cuando la indisponibilidad es la respuesta que se mide (QS-4).
5. **Validez de las mediciones**: datos reiniciados antes de cada corrida, calentamiento no medido, **≥ 3 repeticiones** (se reportan las tres y la mediana) y descripción de la máquina, los recursos y la configuración en `entorno.txt`.
6. **Mismo estímulo, mismo entorno, mismo umbral** antes y después de la táctica. En los escenarios de diseño, la segunda vez se hace **otro cambio de la misma clase**.
7. Primero el **diagnóstico** (qué decisión arquitectónica explica la respuesta), después la táctica. Cada táctica indica categoría (Bass et al.), patrón si aplica, y **costo**.
8. **Tras cada táctica se repiten los otros cinco escenarios** y la suite de D3 (referencia: 56 PASS y 1 FAIL conocido, T24).
9. **Seguridad**: la evidencia es un exploit reproducible, no el reporte de una herramienta. Cada hallazgo se clasifica como confirmado o falso positivo. Solo se ataca el despliegue local del equipo.
10. Escenarios de ejecución: caja negra, por el punto de entrada. Logs, métricas, `docker stats` y código solo sirven para **diagnosticar**.
11. Versiones de herramientas fijadas por tag o digest. Un comando para desplegar y un comando por escenario.
12. Idioma: español. Fuente única del documento: `evidence/team-F-p4-es.md`.

## Cómo no pisarnos
- **Cada archivo tiene un solo dueño:**

| Ruta | Dueño |
|---|---|
| `requirements/REQ-0N-<persona>.md` | La persona |
| `quality/qs-N/`, `experiments/qs-N/`, `results/qs-N/`, `evidence/qs-N.md` | Responsable del escenario |
| `deploy/overlays/qs-N-<tactica>.yml` | Responsable del escenario |
| `docker-compose.yml`, `deploy/` (base), `scripts/`, `quality/base/` | Juan (REQ-00). Base congelada: se cambia solo por acuerdo |
| `README.md` | Cada quien, **solo su fila** del tablero |
| `evidence/team-F-p4-es.md` | Juan (REQ-05); los demás entregan su `evidence/qs-N.md` |

- **Una táctica de despliegue o configuración es un overlay, nunca una edición de la base**: `docker compose -f docker-compose.yml -f deploy/overlays/qs-N-x.yml up -d --wait`. Así se prueba sola, se combina con las otras y se revierte quitando un `-f`.
- **Cada táctica la decide el responsable del escenario.** Si cambia algo que otro mide (réplicas, hash de contraseñas, límites de CPU, realm), se avisa antes. Las réplicas las define Juan (QS-4); si Jeyson las necesita en QS-2, reutiliza ese overlay.
- Ramas `d4/jeyson`, `d4/diana` y `d4/juan` desde `entregable-4`; integración por PR a `entregable-4`.
- **Nunca dos mediciones a la vez en la misma máquina.** Cada quien desarrolla en la suya; las cifras de "antes" y "después" que van al PDF salen **de una sola máquina de referencia, la de Juan**.

## Decisiones
| # | Decisión | Por qué |
|---|---|---|
| D-1 | Reutilizar la imagen de D2 sin reconstruir | Misma versión bajo prueba en D1–D4 |
| D-2 | Seis escenarios, uno por atributo | Cumple 3 + 3 y respeta el reparto del equipo |
| D-3 | HAProxy como único punto de entrada **desde la base**, con una sola instancia de Keycloak detrás | Al añadir réplicas no cambian ni la URL ni el estímulo. Tiene chequeos activos de salud |
| D-4 | Keycloak con límites explícitos: 2 vCPU y 2 GB | Sin límites, el resultado depende del portátil de cada uno. Con 2 vCPU, la guía de Keycloak predice ≈ 30 logins/s (`perf_recommendations.adoc:23`) |
| D-5 | Umbrales de QS-1 y QS-2 tomados de los SLO de ejemplo de Keycloak: p95 < 250 ms, errores de servidor < 0,1 % | Fuente oficial en el commit bajo prueba (`keycloak-service-level-indicators.adoc:59-67`) |
| D-6 | Las reglas de validación de QS-6 atacan defectos ya encontrados (`D3:H-2`, `D2:H-1`) | El cambio tiene valor real y ya se sabe cómo comprobarlo |
| D-7 | Juan hace REQ-00 y REQ-05; la máquina de referencia es la suya | Decidido el 2026-12-12 |
| D-8 | Las rutas de k6 son relativas a `quality/` (`run qs-1/load.js`) | Git Bash en Windows reescribe las que empiezan por `/` |
| D-9 | Los usuarios se importan con la contraseña ya hasheada por la misma imagen, con su política por defecto | El arranque baja de 75 s a 49 s y verificar la contraseña en cada login cuesta lo mismo |
| D-10 | Los miembros de organizaciones son siempre los primeros 1.000 usuarios | En la variación de 10.000 solo crece el realm. Además, importar 10.000 miembros tardaba 14 min; así, 59 s |

## Plan
Detalle en `requirements/README.md`; avance en el tablero de `README.md`.
- [x] Especificar los seis escenarios con umbral y fuente *(2026-12-12; Jeyson y Diana aprobaron sus umbrales)*
- [x] REQ-00 Base común: despliegue, datos, herramientas *(2026-12-12; desplegada también por Jeyson y Diana el 14-dic)*
- [x] REQ-01 Jeyson: QS-1, QS-2 *(2026-12-14; cifras de su máquina, imagen `b2eeb3a9…`: se repiten en REQ-04)*
- [x] REQ-02 Diana: QS-3 *(2026-12-15; cifras de su máquina: se repiten en REQ-04)*
- [x] REQ-03 Juan: QS-4, QS-5, QS-6 *(2026-12-12; falta repetirlos junto con QS-1, QS-2 y QS-3 en REQ-04)*
- [x] REQ-04 Regresión cruzada con las tácticas combinadas *(2026-12-15; QS-2 pasa en la máquina de referencia: se agregó la variación QS-2b)*
- [ ] REQ-05 Documento final `team-F-p4`
