# Delivery 3 — Verificación funcional a nivel de sistema (Keycloak · Organizations) · Equipo F

Requisito: Docker Desktop encendido. Todo se ejecuta desde esta carpeta.

## Desplegar (un comando)
```bash
docker compose up -d --wait      # Keycloak (localhost:18080, admin/admin) + PostgreSQL + Mailpit (localhost:18025)
```
Puertos configurables con `KC_PORT` y `MAILPIT_PORT`. Si la imagen `team-f/keycloak:999.0.0-SNAPSHOT-d22c7c58` no existe, construirla con los scripts de REQ-00 de `../delivery2`.

## Correr las pruebas
```bash
bash scripts/run-system-tests.sh                   # suite completa → results/<fecha>/
bash scripts/run-system-tests.sh --label x -k ui   # con etiqueta y filtro de pytest
```
Exit: 0 todo PASS · 1 algún FAIL · 3 todo INCONCLUSO (sistema no disponible).
Cada corrida deja `pytest.log`, `veredictos.txt/json`, `trazabilidad.txt`, `entorno.txt` y capturas de los escenarios de UI que fallan.

Equivalente sin script: `docker compose --profile tests run --rm system-tests -v -rs`.

Alternativa en el host, al estilo del laboratorio (**no probada en este equipo**; Selenium Manager descarga el driver del Chrome local):
```bash
cd system-tests && pip install -r requirements.txt
BASE_URL=http://localhost:18080 MAIL_URL=http://localhost:18025 pytest -v
```

## Experimentos y exploración
```bash
bash scripts/experimento.sh E1.1|E1.2|E1.3|E2.1|E2.2a|E2.2b|E2.3   # aplica, corre y revierte
python scripts/exploratoria.py                                     # sesión exploratoria X01–X18
```

## Documento
```bash
python -I scripts/generar-pdf.py   # evidence/team-F-p3-es.md → team-F-p3.pdf (requiere python-markdown y Chrome/Edge)
python -I scripts/generar-pptx.py  # presentación → team-F-p3-presentacion.pptx (requiere python-pptx; contenido de evidence/team-F-p3-deck.md)
```

## Limpiar
```bash
docker compose down -v             # borra contenedores y el volumen de datos
docker image rm team-f/keycloak:999.0.0-SNAPSHOT-d22c7c58-E1.2   # imagen del experimento E1.2, si existe
```

## Mapa
| Carpeta | Contenido |
|---|---|
| `docs/` | Enunciado y laboratorio |
| `requirements/` | REQ-00…REQ-11 |
| `deploy/`, `docker/`, `docker-compose.yml` | Despliegue y runner |
| `system-tests/` | Suite (pytest + Selenium + Page Object) |
| `scripts/` | Runner, experimentos, exploración, configuración del realm, PDF |
| `experiments/` | Imagen mutada de E1.2 |
| `assets/` | Fuentes (OFL) del PDF y de la presentación, y escudo de la portada |
| `results/` | Todas las corridas (referencia: `20261207-191148-referencia`) |
| `evidence/` | Evidencia por REQ y documento final |
| `bitacora/` | Historia de las sesiones |
