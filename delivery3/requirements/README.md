# Requerimientos — Delivery 3 (Verificación funcional a nivel de sistema, Equipo F)

Especificaciones ejecutables por Claude Code, una unidad de trabajo por archivo: objetivo, insumos, tareas, criterios de aceptación y bitácora. Igual que en D2.
Leer primero `../CLAUDE.md` y los dos PDF de `../docs/`.

## Orden y dependencias

| REQ | Tema | Depende de | Cubre (PDF Delivery 3) | Estado |
|---|---|---|---|---|
| [REQ-00](REQ-00-version-bajo-prueba.md) | Versión bajo prueba | — | §4.1 sección 2 | Hecho |
| [REQ-01](REQ-01-despliegue-un-comando.md) | Despliegue con un comando y control de datos | 00 | §3.3 | Hecho |
| [REQ-02](REQ-02-funcionalidades-requisitos.md) | Funcionalidades (riesgo) y FR con fuente | — | §3.1 | Hecho |
| [REQ-03](REQ-03-diseno-casos.md) | Diseño de casos (técnicas y 2 escenarios encadenados) | 02 | §3.2 | Hecho |
| [REQ-04](REQ-04-entorno-pruebas.md) | `conftest.py`: criterio de entrada, clientes, trazabilidad | 01 | §3.3 | Hecho |
| [REQ-05](REQ-05-pruebas-api.md) | Casos por la API | 03, 04 | §3.3 | Hecho |
| [REQ-06](REQ-06-escenarios-ui.md) | Escenarios por la UI: Selenium + Page Object | 03, 04 | §3.3 | Hecho |
| [REQ-07](REQ-07-experimentos.md) | Experimentos "romper a propósito" | 05, 06 | Lab 3 §4.5, §5.4 | Hecho |
| [REQ-08](REQ-08-sesion-exploratoria.md) | Sesión exploratoria | 01 | Lab 3 §6; §4.1 sección 7 | Hecho |
| [REQ-09](REQ-09-runner-un-comando.md) | Un comando para correr con evidencia | 04 | §3.3 | Hecho |
| [REQ-10](REQ-10-adecuacion.md) | Matriz de trazabilidad y no verificados | 05–08 | §3.4 | Hecho |
| [REQ-11](REQ-11-documento-final.md) | Documento `team-F-p3` | 00–10 | §4 | **Borrador** (faltan nombres y PDF) |

## Definición de "hecho" común
1. **Caja negra**: ningún test lee la BD, los logs ni el código. Estímulo por la UI o la API; observación en la frontera (respuesta, pantalla, correo en Mailpit, *token*).
2. Cada test lleva `@pytest.mark.fr(...)` con el ID del caso igual al de la tabla de diseño.
3. Si el sistema no está disponible → **INCONCLUSO**, nunca FAIL.
4. Nada se reporta sin haberse ejecutado; toda cifra cita una carpeta de `../results/`.
5. **Un test que destapa un defecto real conserva el esperado del requisito y queda en FAIL**; no se ajusta al comportamiento observado.
6. No se toca `../delivery1/`, `../delivery2/` ni `../keycloak/`. Los experimentos que cambian el sistema se revierten en el mismo script, y se verifica que se revirtieron.
