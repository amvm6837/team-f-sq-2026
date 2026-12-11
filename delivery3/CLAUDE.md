# CLAUDE.md — Delivery 3 (Verificación funcional a nivel de sistema) · Equipo F · Software Quality 2026-II

## Contexto
- **Entrega: viernes 11-dic-2026, antes de 23:59**, PDF `team-F-p3` por Classroom (lo sube una sola persona).
- Referencias obligatorias:
  - `docs/[SQ_2026ii] - Laboratory 3.pdf`: el **modelo a imitar**. Despliegue con un comando → requisitos verificables → casos por la API (amplitud) → escenarios de UI con Page Object → "romper a propósito" (E#.#) → sesión exploratoria.
  - `docs/[SQ_2026ii] - Project Delivery 3.pdf`: secciones 3.1–3.4 y documento de 7 secciones.
- Sistema bajo prueba: Keycloak `999.0.0-SNAPSHOT` (`main@d22c7c58`), imagen `team-f/keycloak:999.0.0-SNAPSHOT-d22c7c58` construida en D2 (REQ-00). Feature: **Organizations**.

## Reglas
1. **Caja negra.** Estímulo por la UI o la API pública; observación en la frontera: respuesta, pantalla, correo en Mailpit, *token*. Ningún test lee la BD, los logs ni el código. El código solo se usa para **diagnosticar** un FAIL, fuera del veredicto.
2. **No tocar** `../keycloak/`, `../delivery1/` ni `../delivery2/`. Los experimentos que cambian el sistema se aplican y revierten en `scripts/experimento.sh`; E1.2 usa una imagen derivada (`experiments/e1.2/`).
3. **Nada se reporta sin haberse ejecutado.** Toda cifra cita una carpeta de `results/`.
4. **Sistema no disponible → INCONCLUSO**, nunca FAIL (criterio de entrada en `conftest.py`).
5. **Esperados desde los requisitos, no desde lo observado.** Las suposiciones van marcadas **[Suposición]** y se fijan antes de ejecutar. Un test que destapa un defecto real queda en FAIL (T24 → H-1).
6. Cada test lleva `@pytest.mark.fr(...)`; el ID (`T##`, `U#`) coincide con `evidence/diseno-casos-REQ-03.md`.
7. **Datos únicos por test**; sin limpieza entre tests; `docker compose down -v` vuelve al estado inicial.
8. UI: todo selector y toda espera van en `system-tests/pages.py`; esperas por condición, nunca `sleep`.
9. Idioma del documento: español. Fuente única: `evidence/team-F-p3-es.md` → `scripts/generar-pdf.py`.

## Decisiones
| # | Decisión | Por qué |
|---|---|---|
| D-1 | Reutilizar la imagen de D2 sin reconstruir | Misma versión bajo prueba en D1–D3; build de ≈ 20 min evitado |
| D-2 | Runner Python + pytest + Selenium (como el lab), **dentro de un contenedor** del mismo Compose (perfil `tests`) | Solo exige Docker Desktop; versiones fijadas; red interna `keycloak:8080` |
| D-3 | Puertos del host 18080/18025 (configurables) | 8080, 8081 y 5432 ocupados por otros proyectos |
| D-4 | Mailpit = SMTP externo y **punto de observación** | Análogo al *journal* de WireMock del lab |
| D-5 | *Healthcheck* = `GET /realms/team-f` → 200 | `/health/ready` da UP antes de importar el realm (`results/20261207-191047-arranque-inconcluso`) |
| D-6 | Chrome con `--unsafely-treat-insecure-origin-as-secure=http://keycloak:8080` | La Admin Console necesita Web Crypto (PKCE) y el despliegue es HTTP |
| D-7 | Amplitud por API (51 casos), UI solo para 6 escenarios | Lab 3 §5; E1.2 vs E2.1 lo confirman |

## Plan
- [x] REQ-00 Versión bajo prueba
- [x] REQ-01 Despliegue con un comando y control de datos
- [x] REQ-02 Funcionalidades y FR
- [x] REQ-03 Diseño de casos
- [x] REQ-04 `conftest.py`
- [x] REQ-05 Casos por API
- [x] REQ-06 Escenarios de UI
- [x] REQ-07 Experimentos
- [x] REQ-08 Sesión exploratoria
- [x] REQ-09 Runner
- [x] REQ-10 Adecuación
- [x] REQ-11 Documento final: nombres en §1, tabla de casos como **Anexo A**, URL del repositorio en §2; PDF con el formato de la entrega 2 (`docs/[REFERENCIA] team-F-p2.docx.pdf`), generado el 11-dic

Estado y detalle: `requirements/README.md`; historia: `bitacora/`.
