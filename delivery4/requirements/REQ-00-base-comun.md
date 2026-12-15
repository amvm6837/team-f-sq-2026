# REQ-00 — Base común · Dueño: Juan · **Hecho** (2026-12-12)

Evidencia: `../evidence/base-REQ-00.md`. Comandos: `../README.md`.

## Objetivo
Un solo comando levanta el mismo sistema, con los mismos datos, en la máquina de cualquiera.

## Tareas
1. `docker-compose.yml`, proyecto `team-f-delivery4`, a partir del de D3: PostgreSQL, Mailpit y Keycloak con la imagen de D2. Puertos configurables y distintos de los de D3 (propuesta: 28080 y 28025).
2. HAProxy como **único punto de entrada**, con una instancia detrás y chequeo de salud. Keycloak con `--proxy-headers=xforwarded`.
3. Límites de Keycloak: 2 vCPU y 2 GB. Fijar también los de PostgreSQL.
4. Realm versionado a partir del de D3: 1.000 usuarios con contraseña conocida y 100 organizaciones de 10 miembros, generados por un script. **Configuración de seguridad por defecto**: no activar la protección contra fuerza bruta (es lo que mide QS-3).
5. Reinicio de datos: `docker compose down -v` y `docker compose up -d --wait`. Medir cuánto tarda. El *healthcheck* sigue siendo `GET /realms/team-f` → 200 (D3, D-5).
6. Herramientas en un perfil `tools`: k6 y ZAP, con versión fijada.
7. Perfil `regresion`: la suite de D3, montada en solo lectura desde `../delivery3/system-tests`, apuntando al punto de entrada y escribiendo en `../results/`.
8. `scripts/entorno.sh`: escribe `entorno.txt` (CPU, RAM, versión de Docker, límites, imágenes con su id, overlays activos, commit).

## Criterios de aceptación
- [x] Dos integrantes despliegan en máquinas distintas con el mismo comando. Juan; Diana con la misma imagen (`results/regresion/20261215-112305/entorno.txt`, `sha256:737499e34b31…`); Jeyson con otra construcción de la imagen (ver REQ-01).
- [x] Después de reiniciar hay exactamente 1.000 usuarios y 100 organizaciones.
- [x] La suite de D3 da el resultado de referencia (56 PASS, FAIL en T24). Cualquier diferencia se explica antes de seguir.
- [x] Los comandos están en `../README.md`.
- [x] Base congelada: desde aquí, los cambios van en overlays.

## Bitácora
- **2026-12-12** — Hecho en la máquina de Juan.
  - HAProxy: con `init-addr libc`, dos réplicas ocupaban los cuatro puestos y el reparto quedaba sesgado. Con `init-addr none` reparte parejo.
  - Datos: importar 10.000 miembros tardaba 14 min. Primero se culpó al hash de las contraseñas; era la búsqueda de cada miembro en una transacción cada vez más grande. Se fijaron los miembros en 1.000 (D-10).
  - Una contraseña mala da **400**, no 401: cambió en Keycloak 26.6 (`changes-26_6_0.adoc:213-215`). Importa para el script de QS-3.
- **2026-12-15** — Criterio de la segunda máquina cumplido: Jeyson (14-dic, 12 CPU) y Diana (14-dic, 4 CPU y 6 GB) desplegaron con el mismo comando y pasaron `base/verificar.js`; la suite de D3 dio la referencia en la de Diana.
