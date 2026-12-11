# REQ-07 — Experimentos "romper a propósito" (Lab 3 §4.5 y §5.4, adaptados a Keycloak)

Cada experimento lo aplica, corre y revierte `bash scripts/experimento.sh <ID>`.
Después de los experimentos se corrió dos veces la suite completa (`…-190731`, `…-190803`): los veredictos son idénticos a la referencia, así que **todo quedó revertido**.

| Exp. | Qué se rompe (y cómo) | Análogo del lab | Resultado | Corrida |
|---|---|---|---|---|
| **E1.1** | Se detiene el punto de entrada: `docker compose stop keycloak` | E1.1 | **57 INCONCLUSO**, 0 FAIL, exit 3. Motivo: `INCONCLUSIVE: the system is not available … (ConnectionError)` | `20261207-190025-E1.1` |
| **E1.2** | **Una versión nueva con un defecto**. Imagen `…-E1.2`: la imagen bajo prueba con **una** clase recompilada (`experiments/e1.2/Dockerfile`). La mutación (`experiments/e1.2/mutacion.diff`) es `if (parts < MIN_DOMAIN_PARTS)` → `<=` en `Organizations.java:367` | E1.2 (`>` → `>=`) | **Solo T19 pasa a FAIL**: el valor límite de 2 partes base. T24 sigue en FAIL por H-1. Los 6 escenarios de UI pasan: ninguno usa un comodín de 2 partes. `FR-06 8 tests 6 passed, 2 failed: T19 T24` | `20261207-190133-E1.2` |
| **E1.3** | **El entorno no es el de producción**: el realm se publica con `frontendUrl=http://localhost:18080`, la URL "de producción" que vería una persona en el host | E1.3 (la zona horaria) | **4 escenarios de UI pasan a FAIL** (U3, U4, U5, U6). Los 51 casos de API siguen igual que en la referencia (solo T24, por H-1). Los enlaces de los correos y las redirecciones del login apuntan a una dirección que el runner no alcanza | `20261207-190234-E1.3` |
| **E2.1** | **Un defecto que solo la UI muestra**: el cliente `account-console` queda sin *redirect URIs* válidas | E2.1 | **2 escenarios de UI pasan a FAIL** (U3, U4). Los 51 casos de API siguen igual que en la referencia (solo T24): el registro por invitación y el login dejan de terminar en la cuenta, y ningún caso de API lo ve | `20261207-190323-E2.1` |
| **E2.2a** | **No esperar al sistema**: `E22_WAIT=none` anula `_settle` | E2.2 (`pass`) | **No determinista**: 3 corridas → U3; U3; U3 + U4. Al seguir el enlace, el test lee la URL antes de que termine la redirección | `…-190515`, `…-190636`, `…-190701-E2.2a` |
| **E2.2b** | **Un tiempo fijo**: `E22_WAIT=sleep1` (1 s) en lugar de la condición | E2.2 (`time.sleep(1)`) | 6/6 PASS, pero en **40,5 s** frente a ≈ 27 s con esperas por condición (+50 %). En una máquina más lenta, 1 s puede no alcanzar | `20261207-190543-E2.2b` |
| **E2.3** | **Un cambio que la especificación no fija**: vigencia de las invitaciones de 12 h a **10 min** (`actionTokenGeneratedByAdminLifespan` 43200 → 600) | E2.3 (`ORDER BY`) | **Todo igual** que la referencia (56 PASS, 1 FAIL = T24). Se verificó que el cambio tuvo efecto: `expiresAt − sentDate` = 43 200 s → 600 s (`vigencia-verificada.txt`) | `20261207-190431-E2.3` |

## Lo que muestran

1. **Inconcluso no es fallo (E1.1).** Sin el criterio de entrada, la corrida habría reportado 57 "defectos" que no existen.
   El mismo mecanismo protegió la corrida tras el despliegue limpio: el sistema estaba "sano", pero sin el realm de pruebas (`despliegue-REQ-01.md` §2).
2. **La amplitud viene de la API (E1.2).** Un defecto de valor límite lo encuentra **un** caso, y la matriz dice **qué** requisito afecta (FR-06), no **dónde** está en el código: eso es trabajo de los niveles inferiores.
   Ningún escenario de UI lo habría visto.
3. **Hay defectos que solo ve un escenario de extremo a extremo (E2.1, E1.3).** Los 51 casos de API no cambian su veredicto, pero la persona **no puede terminar** el registro por invitación.
   Se parece al E2.1 del laboratorio: la configuración de lo que la UI ofrece existe en un lugar que la API no recorre.
   Aquí es el cliente al que vuelve la persona tras aceptar.
4. **Cada diferencia con producción es un riesgo (E1.3).** Con la URL pública "real", el entorno de pruebas deja de poder seguir sus propios enlaces.
   Además, esos 4 FAIL **no son defectos del sistema**: son del entorno, y el criterio de entrada no los detectó porque solo comprueba la API.
   **Mejora identificada (no implementada)**: que el criterio de entrada también siga un enlace del realm desde el runner.
5. **Esperar condiciones, no tiempos (E2.2).** Sin esperas el resultado depende de la carrera (U4 falló en 1 de 3 corridas). Con un tiempo fijo pasa, pero es más lento y frágil.
   En Keycloak, las páginas de login se renderizan en el servidor y WebDriver ya espera esa navegación. Por eso sin esperas fallan sobre todo los pasos con redirecciones encadenadas o *JavaScript* (U3 y el cambio de estado de U4), no todos.
6. **Lo que la especificación no fija, no se verifica (E2.3).** Pasar de 12 h a 10 min de vigencia cambia mucho la experiencia: una persona que abre el correo al día siguiente ya no puede entrar.
   Ningún FR fija la vigencia, así que ningún test lo detecta. ¿Es un defecto? Solo si el requisito dice cuánto debe durar una invitación: es una pregunta de **aceptación**, no de verificación.
