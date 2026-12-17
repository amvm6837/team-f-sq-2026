# Delivery 4 — Verificación no funcional a nivel de sistema (Keycloak · Organizations) · Equipo F

**Entrega: viernes 18-dic-2026, 23:59**, PDF `team-F-p4`. Reglas y decisiones: [`CLAUDE.md`](CLAUDE.md). Historias: [`requirements/`](requirements/README.md).

> **Estado al 2026-12-15:** los seis escenarios tienen primer veredicto, táctica y segunda verificación, con cifras de la máquina de cada responsable. Falta REQ-04 (regresión cruzada en la máquina de Juan, que da también las cifras del PDF) y REQ-05.

## Tablero
Cada quien actualiza **solo su fila**. Valores: `—` pendiente · `En curso` · `Hecho`. En veredictos: `PASS`, `FAIL` o `INCONCLUSO`, con enlace a `results/`.

| ID | Atributo | Responsable | Umbral aprobado | Prueba lista | 1.er veredicto | Diagnóstico | Táctica | Veredicto después | Evidencia escrita |
|---|---|---|---|---|---|---|---|---|---|
| [QS-1](requirements/REQ-01-jeyson.md) | Performance | Jeyson | Hecho (12-dic) | Hecho | [PASS](results/qs-1/20261215-135223-cruzada-base/); variación 10.000: [PASS](results/qs-1/20261214-092009-usuarios-10000/) (desarrollo) | No aplica (PASS) | No aplica; repetido con la de QS-2 | [PASS](results/qs-1/20261215-142204-cruzada-qs-2/) | [Hecho](evidence/qs-1.md) |
| [QS-2](requirements/REQ-01-jeyson.md) | Escalabilidad | Jeyson | Hecho (12-dic) | Hecho | [PASS](results/qs-2/20261215-140008-cruzada-base/); variación QS-2b (400): [FAIL](results/qs-2/20261215-203304-qs-2b-400-base/) | Hecho | Hecho (4 vCPU) | [PASS](results/qs-2/20261215-204055-qs-2b-400-cpu4/) | [Hecho](evidence/qs-2.md) |
| [QS-3](requirements/REQ-02-diana.md) | Seguridad | Diana | Hecho (12-dic) | Hecho | [FAIL](results/qs-3/20261214-223443-base-ataque/) | Hecho | Hecho (bloqueo temporal) | [PASS](results/qs-3/20261214-231003-bloqueo-ataque/); variación: [FAIL](results/qs-3/20261214-233156-bloqueo-variacion/) | [Hecho](evidence/qs-3.md) |
| [QS-4](requirements/REQ-03-juan.md) | Deployabilidad | Juan | Hecho (12-dic) | Hecho | [FAIL](results/qs-4/20261212-123057-base-qs-4-metricas/) | Hecho | Hecho | [PASS](results/qs-4/20261212-131044-replicas-qs-4-log-json/) | [Hecho](evidence/qs-4.md) |
| [QS-5](requirements/REQ-03-juan.md) | Integrabilidad | Juan | Hecho (12-dic) | Hecho | [FAIL](results/qs-5/20261212-132853-portal-b2b-guia/) | Hecho | Hecho | [PASS](results/qs-5/20261212-133200-facturacion-propio/) | [Hecho](evidence/qs-5.md) |
| [QS-6](requirements/REQ-03-juan.md) | Modificabilidad | Juan | Hecho (12-dic) | Hecho | [PASS](results/qs-6/20261212-122227-ensayo-1/); variación QS-6b: [FAIL](results/qs-6/20261212-122826-ensayo-2-bd-nueva/) | Hecho | Hecho | [PASS](results/qs-6/20261212-123049-tactica/) | [Hecho](evidence/qs-6.md) |

| Trabajo común | Responsable | Estado |
|---|---|---|
| [REQ-00](requirements/REQ-00-base-comun.md) Base común | Juan | Hecho; desplegada también en las máquinas de Jeyson y Diana |
| [REQ-04](requirements/REQ-04-regresion-cruzada.md) Regresión cruzada | Participan todos; se mide en la máquina de Juan | Hecho (15-dic) |
| [REQ-05](requirements/REQ-05-documento-final.md) Documento y entrega | Juan | Documento revisado y aprobado por el equipo (16-dic); falta subirlo a Classroom |

## Calendario propuesto
| Fecha | Meta |
|---|---|
| Sáb 12 – dom 13 | Aprobar umbrales y terminar REQ-00 |
| Lun 14 – mar 15 | Primer veredicto de los seis escenarios |
| Mié 16 | Diagnóstico, táctica y segunda verificación (al menos dos) |
| Jue 17 | Regresión cruzada y borrador completo |
| Vie 18 | Revisión, PDF y entrega |

## Mínimos del enunciado
- [x] 6 escenarios especificados con sus seis elementos
- [x] ≥ 2 de ejecución (QS-1, QS-2, QS-3) y ≥ 2 de diseño (QS-4, QS-5, QS-6)
- [x] Despliegue con un solo comando
- [x] ≥ 3 repeticiones por escenario medido, con datos reiniciados y calentamiento (QS-1 a QS-4; QS-5 y QS-6 con tabla de medidas)
- [x] Hallazgos de seguridad confirmados con un exploit, o descartados ([triage de QS-3](evidence/qs-3.md))
- [x] ≥ 2 escenarios o variaciones que fallan, con táctica y segunda verificación (QS-2b, QS-3, QS-4, QS-5 y QS-6b)
- [x] Los demás escenarios repetidos tras cada táctica ([matriz de REQ-04](requirements/REQ-04-regresion-cruzada.md))
- [ ] PDF de 7 secciones entregado

## Cómo trabajar
1. Rama propia desde `entregable-4`: `d4/<nombre>`. PR a `entregable-4`.
2. Editar solo los archivos propios (tabla en [`CLAUDE.md`](CLAUDE.md), "Cómo no pisarnos").
3. Al terminar una corrida: guardar `results/qs-N/<fecha>/`, actualizar `evidence/qs-N.md` y la fila del tablero.
4. Cada quien prueba en su máquina. **Las cifras del PDF se miden en la máquina de Juan**, con todo integrado, incluido el "antes".

## Primera vez
Hace falta Docker Desktop, con al menos 4 CPU y 6 GB para Docker. En Windows, los scripts se corren en Git Bash. Todo se ejecuta desde `delivery4/`.

La imagen de Keycloak **no está en el repositorio ni en internet**. Juan la exporta y la comparte (≈ 760 MB en disco):
```bash
docker save -o keycloak-team-f.tar team-f/keycloak:999.0.0-SNAPSHOT-d22c7c58   # Juan
docker load -i keycloak-team-f.tar                                             # los demás
docker image inspect team-f/keycloak:999.0.0-SNAPSHOT-d22c7c58 --format '{{.Id}}'   # debe empezar por sha256:737499e34b31
```
Si no se puede compartir, se construye con los scripts de REQ-00 de `../delivery2`.

## Desplegar y comprobar
```bash
docker compose up -d --wait                          # ≈ 50 s. Punto de entrada: http://localhost:28080 (admin/admin)
docker compose run --rm k6 run base/verificar.js     # exit 0 = la base es la que suponen los escenarios
docker compose down -v                               # apaga y borra los datos
```
- **Reiniciar los datos entre corridas** = `docker compose down -v` y `docker compose up -d --wait`.
- Correos: http://localhost:28025. Los puertos se cambian con `KC_PORT` y `MAILPIT_PORT`.
- **Datos**: usuarios `miembro-00001` … `miembro-01000`, contraseña `Secreta-123`; organizaciones `org-001` … `org-100`, 10 miembros cada una, con el atributo `plan`. El usuario N está en la organización de sus dos últimas cifras (`00` → `org-100`). Cliente OIDC: `sq-login`.

## Trabajar sobre la base
```bash
# Táctica o variación: un overlay, sin tocar docker-compose.yml
docker compose -f docker-compose.yml -f deploy/overlays/qs-N-x.yml up -d --wait

# Carga con k6: rutas relativas a quality/ y, para guardar, a ../results/
docker compose run --rm k6 run qs-1/load.js

# ZAP: la carpeta del informe debe existir antes
mkdir -p results/qs-3/zap
docker compose run --rm zap zap-baseline.py -t http://lb:8080/realms/team-f/account -r qs-3/zap/informe.html -I

# Regresión funcional (suite de D3), después de cada táctica
bash scripts/regresion.sh

# Entorno de cada corrida (límites, imágenes, overlays, qué más corre en la máquina)
bash scripts/entorno.sh > results/qs-N/<fecha>/entorno.txt
```
- Dentro de la red de Docker el punto de entrada es `http://lb:8080`; desde el host, `http://localhost:28080`.
- HAProxy descubre hasta 4 instancias de Keycloak: añadir réplicas no exige tocar su configuración.
- `regresion.sh` crea datos: reiniciar antes de medir otra cosa.

## Mapa
| Carpeta | Contenido | Estado |
|---|---|---|
| `docs/` | Enunciado y laboratorio | Existe |
| `requirements/` | Historias por persona y trabajo común | Existe |
| `docker-compose.yml`, `deploy/`, `scripts/`, `quality/base/` | Base común (congelada) | Existe |
| `deploy/overlays/` | Tácticas y variaciones | Por crear |
| `quality/qs-N/` | Prueba de cada escenario | Por crear |
| `experiments/qs-N/` | Cambios de prueba: parches, imágenes derivadas | Por crear |
| `results/` | Corridas: `base/` y `regresion/` ya existen; `qs-N/`, por crear | Empezada |
| `evidence/` | `base-REQ-00.md`; `qs-N.md` por escenario y documento final | Empezada |
| `bitacora/` | Historia de las sesiones, un archivo por persona y día | Por crear |
