# REQ-06 — S1: Keycloak ↔ PostgreSQL (K1)

Equipo F · 2026-12-01 · Alimenta las **secciones 6 y 8** del documento `team-F-p2` (REQ-13).
Casos: `diseno-casos-REQ-04.md` (D1–D15). Contrato: `contratos-REQ-03.md` §2 (K1-##).
Código: `../it/src/test/java/team/f/it/s1/` (`S1KeycloakPostgresTest`: D1–D12 y D15; `S1FallasTest`: D13 y D14).
Comando: `bash scripts/suite.sh s1`. Todo lo que sigue sale de `../results/s1/`.

## 1. Resultado con el sistema intacto

Corridas `../results/s1/20261201-163320/` y `../results/s1/20261201-163730/`. Los veredictos son **idénticos** en las dos: 16 tests, **10 PASS y 6 FAIL**, 0 ERROR, 0 contenedores residuales, unos 125 s por corrida.

| ID | Aspecto | Veredicto | Observado (`s1-observado.txt`) |
|---|---|---|---|
| D1 | Conectividad | PASS | Existen `org`, `org_domain` y `org_invitation`; `membership_type` es NOT NULL |
| D2 | Interfaz | PASS | 201. `ALIAS = NAME`, `ENABLED = true`, `GROUP_ID` → grupo con `TYPE = 1` |
| D3 | Límite 255 | PASS | 201. `name` de 255 caracteres guardado íntegro |
| **D4** | Límite 256 | **FAIL → H-1** | **500** `{"error":"unknown_error"}` en lugar de 400. 0 filas nuevas (sin datos parciales) |
| D5 | Codificación | PASS | `Organización Ñandú ✓` y `Descripción — prueba ✓ ü 日本 😀` idénticos en la API y en la BD |
| D6 | Alias inválido | PASS | 400 `Organization alias contains invalid characters.`, 0 filas |
| **D7** | Límite 4000/4001 | **FAIL → H-1** | 4000 → 201 íntegra; 4001 → **500** (`value too long for type character varying(4000)`), 0 filas nuevas |
| **D8** | Límite 2048/2049 | **FAIL → H-1** | 2048 → 201 íntegra; 2049 → **500** (`varchar(2048)`), 0 filas nuevas |
| **D9** | Límite 255/256 (alias) | **FAIL → H-1** | 255 → 201 íntegro; 256 → **500** (`varchar(255)`), 0 filas nuevas |
| D10 | Dominio compartido | PASS | B → 400 `Domain d10.test is already linked to organization d10-a…`; `d10.test` sigue siendo solo de A; 0 filas de B |
| D11 | Duplicado secuencial | PASS | 201 y luego 409 `A organization with the same name already exists.`; 1 fila |
| **D12** | Carrera | **FAIL → H-2** | Las 5 rondas dejan **1 fila** (la BD defiende), pero las respuestas son `{201=1, 409=5, 500=4}` y luego `{201=1, 500=9}` ×4: **500** en lugar de 409 |
| **D13** | BD no responde | **FAIL → H-3** | **Sin respuesta en 35 s**: el cliente abandona. Al quitar el *toxic* vuelve en < 0,1 s; sin filas parciales |
| D14 [reset_peer] | Conexión cortada | PASS | 500 en 15 ms; vuelve en 71 ms; sin filas parciales |
| D14 [bd_caida] | BD caída | PASS | 500 en 9 ms; vuelve en 4,1 s; sin filas parciales |
| D15 | Membresía | PASS | 201 y luego 409; 1 fila `UNMANAGED` en el grupo de la organización |

Los 6 FAIL **conservan el esperado del contrato** (regla 7 de "hecho"): no se ajustaron al comportamiento observado.

## 2. Hallazgos (para REQ-13 §8)

Causa confirmada en `keycloak-compartido.log` / `keycloak-s1-fallas.log` de las corridas intactas (E4.2 del laboratorio: observar cada parte).

| ID | Partes y conector | Esperado (cláusula) | Observado | Causa en el log |
|---|---|---|---|---|
| **H-1** | Keycloak (Admin REST) → PostgreSQL, K1 | Exceder un límite del almacén → **400** `{errorMessage}` y 0 filas (K1-05, [Equipo]; la API declara 400 para datos inválidos) | **500** `{"error":"unknown_error","error_description":"For more on this error consult the server log."}` en `name` 256, `alias` 256, `description` 4001 y `redirectUrl` 2049. Sin filas parciales. | `PSQLException: ERROR: value too long for type character varying(255/4000/2048)`. El límite existe **solo en la BD**: ningún lado lo valida antes. Es el caso "componentes que pasan solos y fallan juntos" (lab E1.2), con una sola copia del límite. |
| **H-2** | Keycloak → PostgreSQL, K1, bajo concurrencia | 10 altas simultáneas del mismo nombre → 1 fila, un 201 y el resto **409** (K1-07) | 1 fila y un 201 (la BD defiende la invariante), pero entre 4 y 9 de las 10 respuestas son **500** | `ConstraintViolationException … duplicate key value violates unique constraint "uk_org_name"`. El *check-then-act* (`JpaOrganizationProvider.java:121-123`) traduce a 409 solo el caso secuencial; la violación de la BD no se traduce. |
| **H-3** | Keycloak → PostgreSQL, K1, la BD no responde | 5xx en ≤ 30 s (K1-12) | Sin respuesta: el cliente abandona a los 35 s. La petición termina solo cuando se quita la falla. | `SQL_SLOW … Slow query took 35005 milliseconds [select … from REALM …]`. La petición HTTP no tiene tiempo límite de consulta. Contraste: el *ping* de JGroups sobre la misma BD sí corta (`SocketTimeoutException: Read timed out` a los ~25 s). |

**Observaciones** (no son defectos del contrato de K1, pero sirven para otros REQ):
- **O-1 (para REQ-12)**: durante D13, el *access log* de Keycloak registró `"POST /admin/realms/…/organizations HTTP/2" 200` para una petición que **nunca respondió** al cliente. El *access log* no es un oráculo fiable para peticiones abortadas.
- **O-2 (para REQ-09, cláusula K2-14)**: los 500 inesperados llevan `{"error","error_description"}`, no `{errorMessage}`. El consumidor JS acepta ambos campos (`fetchWithError.ts:1`), pero la forma de error del contrato no es única.

## 3. Experimentos "romper a propósito" y tabla test → experimento

Se activan con `-Dexperiment=E#.#` (`../it/src/test/java/team/f/it/support/Experiments.java`). Se aplican sobre la BD **efímera**, después de la migración, y no tocan `../keycloak`. Se revierten corriendo sin la propiedad: cada corrida crea una BD nueva.
Matriz completa: [`../results/s1/matriz-experimentos.txt`](../results/s1/matriz-experimentos.txt).

| Exp. | Qué se rompe | Previsto | Observado (los tests que ya estaban en rojo en la corrida intacta siguen en rojo) | Carpeta |
|---|---|---|---|---|
| E0.1 | Oráculo JDBC con `5432` escrito a mano | Todos fallan | 13 ERROR + 3 FAIL. **Respondió otro PostgreSQL** del host (`password authentication failed for user "kc"`) | `20261201-164034-E0.1` |
| **E1.2** | `org.name` → `varchar(200)` (límite estrechado en un solo lado) | Solo D3 | **Solo D3** pasa a rojo: 500 en lugar de 201 | `20261201-164251-E1.2` |
| **E1.3** | `DROP CONSTRAINT uk_org_name` (se quita la única defensa) | D12 | D12 sigue en rojo, pero **por otra causa**: 8 y luego 10 filas duplicadas por ronda (`{201=10}`). Confirma que la restricción de la BD es la única defensa ante la carrera (lab E1.3). | `20261201-164508-E1.3` |
| E1.4 | *Trigger* `BEFORE INSERT` que añade `~` a `name` y `alias` | D2, D3, D5, D11 | D2, D3 y D11 pasan a rojo. **D5 no**: Keycloak hace un `UPDATE` después del alta y reescribe el nombre. Era el motivo de E1.10. | `20261201-164723-E1.4` |
| E1.5 | Límites ensanchados en +1 (`name`, `alias` 256; `description` 4001; `redirect_url` 2049) | D4, D7, D8, D9 | Siguen en rojo, pero ahora con **201 y una fila nueva** donde el contrato pide 400 | `20261201-164941-E1.5` |
| E1.6 | *Trigger* que fuerza `membership_type = 'MANAGED'` | D15 | **Solo D15** | `20261201-165157-E1.6` |
| E1.7 | Keycloak conectado a PostgreSQL **sin** Toxiproxy | D13, D14 | D14 (los dos modos) pasa a rojo; D13 sigue en rojo, ahora con **201**. La falla inyectada no llega: muestra que el inyector está en el camino. | `20261201-165414-E1.7` |
| E1.8 | `DROP TABLE org_invitation` | D1 | **Solo D1** | `20261201-165543-E1.8` |
| E1.9 | *Trigger* que guarda los dominios en mayúsculas | D10 | **Solo D10**: B recibe 409 `Duplicate resource error` y el dominio en minúsculas ya no está en la BD | `20261201-165801-E1.9` |
| E1.10 | *Trigger* `INSERT OR UPDATE` con pérdida de caracteres (á→a, Ñ→N, ✓→?) | D5 | **Solo D5**: la API **y** la BD devuelven `Organizacion Nandu ?` | `20261201-170104-E1.10` |

**Cada test de S1 se vio fallar al menos una vez:**

| Test | En rojo con | | Test | En rojo con |
|---|---|---|---|---|
| D1 | E1.8 (FAIL), E0.1 (ERROR) | | D9 | sistema intacto (H-1), E1.5 |
| D2 | E1.4 | | D10 | E1.9 |
| D3 | E1.2, E1.4 | | D11 | E1.4 |
| D4 | sistema intacto (H-1), E1.5 | | D12 | sistema intacto (H-2), E1.3 |
| D5 | E1.10 | | D13 | sistema intacto (H-3), E1.7 |
| D6 | **solo E0.1 (ERROR del oráculo)** | | D14 | E1.7, E0.1 |
| D7 | sistema intacto (H-1), E1.5 | | D15 | E1.6 |
| D8 | sistema intacto (H-1), E1.5 | | | |

**Limitación declarada (D6)**: la regla que verifica D6 (alias sin espacios) la impone **solo Keycloak**, antes de tocar K1. Ningún cambio del lado de la BD puede ponerla en rojo. Solo se la vio fallar con E0.1, es decir, por su oráculo y no por su aserción principal. Para ponerla en rojo por su aserción habría que modificar código de producción (fuera de las reglas de esta carpeta).

## 4. Cierre de S1 (estilo tabla del laboratorio §8)

| | S1 |
|---|---|
| Conector | K1 (JDBC/JPA + Liquibase), con Toxiproxy en el camino |
| La otra parte | PostgreSQL 17.6 real, efímero |
| Oráculo | Conexión JDBC propia, directa a PostgreSQL |
| Qué mostró romperlo | Un límite que solo existe en un lado se convierte en un 500 (H-1). Bajo carrera, la restricción de la BD es la única defensa y su violación también sale como 500 (H-2, E1.3). Una BD que no responde cuelga la petición sin límite (H-3). Una dirección escrita a mano llega a **otra** base de datos (E0.1). El inyector de fallas debe estar en el camino para que la falla exista (E1.7). |
| Qué no puede mostrar | Comportamiento con varias réplicas de Keycloak (K5, residual). Migraciones desde una versión anterior con datos. Bloqueos y rendimiento bajo carga sostenida. El pool de conexiones con otra configuración (`db-pool-*`). |
