# REQ-04 a REQ-06 y REQ-09 — Implementación y ejecución (PDF §3.3)

## 1. Herramientas

| Herramienta | Versión | Para qué |
|---|---|---|
| pytest | 8.3.4 | Runner, marcadores `fr` (trazabilidad) y `ui`, *hooks* para veredictos |
| requests | 2.32.3 | Cliente de la Admin REST, del *token endpoint* del realm y de la API de Mailpit |
| Selenium | 4.27.1 | UI: Admin Console y páginas de login, registro y cuenta del realm |
| Chromium + chromedriver | 156.0.8078.129 (Debian) | Navegador *headless* dentro del contenedor (`HEADED=1` lo muestra si se corre en el host) |
| Docker Compose | v5.5.1 (Docker Desktop) | Despliegue (REQ-01) y contenedor del runner |

Es el mismo stack del laboratorio (Lab 3 §4.2), dentro de un contenedor: solo hace falta Docker Desktop.

## 2. Estructura (calcada de Lab 3 §3.3)

```
delivery3/system-tests/
├── requirements.txt
├── pytest.ini                         marcadores fr y ui
├── conftest.py                        entorno, criterio de entrada, clientes, datos únicos, trazabilidad
├── pages.py                           Page Objects (Admin Console, login, enlace de invitación)
├── test_f1_create_organization.py     F1 por la API: T01–T15
├── test_f2_domains.py                 F2 por la API: T16–T24c
├── test_f3_members.py                 F3 por la API: T25–T32
├── test_f4_invitations.py             F4 por la API + Mailpit: T33–T37
├── test_f5_enable_disable.py          F5 por la API + token: T38–T44
├── test_f6_delete_organization.py     F6 por la API + token: T45–T48
└── test_ui_scenarios.py               U1–U6 de extremo a extremo por la UI (Selenium)
```

## 3. `conftest.py` (REQ-04)

- **Criterio de entrada** (`system_available`, de sesión y `autouse`). Si no responden `GET /realms/team-f` y `GET mailpit/api/v1/info`, **todos** los tests salen como `skip` con el motivo `INCONCLUSIVE: …`. Se registran como **INCONCLUSO**, nunca como FAIL. Si todo fue inconcluso, el runner devuelve **exit 3**.
- **Clientes como los usa un actor**:
  - `Api`: el token de admin se renueva antes de vencer. Expone organizaciones, usuarios, miembros, tipo de membresía e invitaciones.
  - `Api.can_login(usuario)`: el usuario final pide un token al cliente público `sq-login`; ¿lo obtiene?
  - `Mailbox`: el buzón del sistema externo. Filtra por destinatario y espera una **condición** (llegaron *n* correos), no un tiempo fijo.
- **Datos únicos**: `unique()`, `unique_domain()` y `new_suffix()`.
- **Trazabilidad**: `@pytest.mark.fr("FR-xx", …)` en cada test. Los *hooks* imprimen la sección `traceability` (como en el laboratorio) y guardan en `results/<corrida>/`:
  - `trazabilidad.txt`: FR → n.º de tests → veredictos, y los IDs que fallaron;
  - `veredictos.txt` y `veredictos.json`: `PASS|FAIL|INCONCLUSO`, ID, FR, test y motivo con archivo:línea;
  - una captura `.png` por cada escenario de UI que falla.

## 4. Page Object y esperas (REQ-06)

`pages.py` separa la **intención** (los tests hablan de organizaciones, miembros e invitaciones) de la **mecánica** (`data-testid`, XPath, esperas).
Ningún test contiene un selector: si la UI cambia un id, se edita un solo archivo.

| Clase | Qué modela |
|---|---|
| `AdminConsole` | Login del admin. Si la sesión sigue viva, no hay formulario y lo detecta |
| `OrganizationsPage` | Lista y búsqueda, alta, notificación |
| `OrganizationPage` | Interruptor *Enabled*, miembros ("Add realm user"), invitaciones ("Invite new user"), eliminar |
| `RealmLogin` | Login de la persona en **dos pasos** (Organizations activa *identity-first*). "Entró" = la **ruta** de la URL es la consola de cuenta |
| `InvitationLink` | Lo que ve la persona invitada: formulario de registro, correo propuesto, errores |

**Todas las esperas son sobre condiciones observables** (`WebDriverWait` con `visibility_of`, `staleness_of`, el estado del interruptor o la URL), nunca un `sleep`.
`_settle()` concentra las esperas que dependen de la respuesta del sistema. E2.2 la reemplaza para mostrar qué pasa sin ellas.

**Problemas del Page Object encontrados al construirlo** (todos eran del test, no del sistema; ver la bitácora):
1. El segundo login del admin esperaba un formulario que no aparece si la sesión sigue viva.
2. El enlace de una organización deshabilitada incluye la marca "Disabled": se busca por coincidencia parcial.
3. Decidir "entró" porque la URL contiene `/account` daba falsos positivos: esa cadena está en el `redirect_uri` de la página de login. Se decide por la **ruta**.
4. **Intermitencia**: "Node with given id does not belong to the document" en U4 (1 de 4 corridas). La tabla del modal "Add realm user" se vuelve a renderizar tras la búsqueda. Se corrigió así: esperar a que la búsqueda se aplique (1 fila con ese usuario) y volver a localizar el elemento en cada intento de clic. Después: 3 de 3 corridas en verde.

## 5. Un comando por corrida (REQ-09)

```bash
docker compose up -d --wait                          # desplegar
bash scripts/run-system-tests.sh                     # toda la suite: exit 0 / 1 (algún FAIL) / 3 (todo INCONCLUSO)
bash scripts/run-system-tests.sh -k ui_scenarios     # cualquier filtro de pytest
bash scripts/experimento.sh E1.2                     # un experimento: aplica, corre, revierte
docker compose down -v                               # al terminar
```

Equivalente sin el script: `docker compose --profile tests run --rm system-tests -v -rs`.
Al estilo del laboratorio, en el host (no probado en este equipo):

```bash
cd system-tests && pip install -r requirements.txt && BASE_URL=http://localhost:18080 MAIL_URL=http://localhost:18025 pytest -v
```

Selenium Manager descarga el driver para el Chrome del host.

## 6. Resultado de referencia

Corrida `results/20261207-191148-referencia/`, desde un despliegue limpio (`results/referencia/despliegue.log`): **57 tests, 56 PASS, 1 FAIL, 0 INCONCLUSO, 33,2 s, exit 1**.

```
FR-01   3 tests  3 passed               FR-08   2 tests  2 passed
FR-02   4 tests  4 passed               FR-09   4 tests  4 passed
FR-03  11 tests  11 passed              FR-10   6 tests  6 passed
FR-04   2 tests  2 passed               FR-11   3 tests  3 passed
FR-05   3 tests  3 passed               FR-12   2 tests  2 passed
FR-06   8 tests  7 passed, 1 failed   failed: T24
FR-07   5 tests  5 passed               FR-13   8 tests  8 passed
                                        FR-14   5 tests  5 passed
```

El FAIL es un **defecto real** (H-1): un dominio exacto de 11 partes se acepta.
Por la regla del equipo, el test conserva el esperado del requisito y queda en FAIL; no se ajusta ni se desactiva.

**Repetibilidad**: las corridas `results/20261207-185946/`, `…-190731/`, `…-190803/` y `…-191148-referencia/` dan los **mismos veredictos**, sobre un sistema cada vez con más datos de corridas anteriores.
