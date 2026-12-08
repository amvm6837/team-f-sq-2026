"""Entorno de las pruebas de sistema (REQ-04), calcado de Lab 3 §4.2.

- Criterio de entrada: si el sistema no está desplegado, el veredicto es INCONCLUSO (skip), no FAIL.
- Clientes del sistema como los usa un actor: Admin REST (Api), login de un miembro (Api.can_login),
  y el punto de observación externo: el buzón SMTP (Mailpit).
- Datos únicos por test: todos comparten el sistema desplegado, así que nadie depende de lo que otro dejó.
- Trazabilidad: el marcador `fr` relaciona cada test con sus requisitos; los hooks imprimen la matriz
  requisito -> tests -> veredictos y la guardan en results/<corrida>/.

Los tests NUNCA miran dentro del sistema (ni la BD, ni los logs): todo estado se crea y se observa por
la API, la UI o el correo que salió hacia el sistema externo.
"""
import json
import os
import re
import time
import uuid
from collections import defaultdict
from datetime import datetime
from pathlib import Path
from zoneinfo import ZoneInfo

import pytest
import requests
from selenium import webdriver
from selenium.webdriver.chrome.service import Service

BASE_URL = os.environ.get("BASE_URL", "http://localhost:18080").rstrip("/")  # punto de entrada
MAIL_URL = os.environ.get("MAIL_URL", "http://localhost:18025").rstrip("/")  # punto de observación
REALM = os.environ.get("REALM", "team-f")
ADMIN_USER = os.environ.get("ADMIN_USER", "admin")
ADMIN_PASSWORD = os.environ.get("ADMIN_PASSWORD", "admin")
LOGIN_CLIENT = "sq-login"          # cliente público del realm base (deploy/realm/team-f-realm.json)
PASSWORD = "Secreta-123"           # contraseña de los usuarios que crean los tests
TIMEOUT = 15                       # s por petición HTTP: un sistema colgado no cuelga la suite

RESULTS_DIR = Path(os.environ.get("RESULTS_DIR", Path(__file__).resolve().parent.parent / "results"))
RUN_ID = os.environ.get("RUN_ID") or datetime.now(ZoneInfo("America/Bogota")).strftime("%Y%m%d-%H%M%S")


# --- Criterio de entrada ---------------------------------------------------------------------------

def _system_available():
    """El sistema está disponible si responden el punto de entrada (realm base) y el buzón externo."""
    try:
        requests.get(f"{BASE_URL}/realms/{REALM}", timeout=5).raise_for_status()
        requests.get(f"{MAIL_URL}/api/v1/info", timeout=5).raise_for_status()
        return None
    except requests.RequestException as error:
        return f"{type(error).__name__}"


@pytest.fixture(scope="session", autouse=True)
def system_available():
    """Criterio de entrada: si el sistema no está desplegado, el veredicto es inconcluso, no fallo."""
    problem = _system_available()
    if problem:
        pytest.skip(f"INCONCLUSIVE: the system is not available at {BASE_URL} / {MAIL_URL} ({problem})")


# --- Datos únicos -----------------------------------------------------------------------------------

def new_suffix():
    return uuid.uuid4().hex[:8]


@pytest.fixture
def unique():
    """Nombres únicos: los tests comparten el sistema desplegado y nunca dependen de datos ajenos."""
    return lambda text: f"{text}-{new_suffix()}"


@pytest.fixture
def unique_domain():
    """Dominio único (minúsculas) para que ninguna organización de otro test lo reclame antes."""
    return lambda label="org": f"{label}-{new_suffix()}.test"


# --- Cliente de la Admin REST, como la usa un administrador ---------------------------------------

class Response:
    """Lo observable de una respuesta: código, cuerpo, mensaje de error y cabecera Location."""

    def __init__(self, raw):
        self.status = raw.status_code
        self.location = raw.headers.get("Location", "")
        try:
            self.body = raw.json() if raw.content else None
        except ValueError:
            self.body = raw.text

    @property
    def error(self):
        if isinstance(self.body, dict):
            return self.body.get("errorMessage") or self.body.get("error_description") or self.body.get("error")
        return None

    @property
    def created_id(self):
        return self.location.rstrip("/").rsplit("/", 1)[-1] if self.location else None

    def __repr__(self):
        return f"<{self.status} {self.body!r}>"


class Api:
    """Admin REST del realm bajo prueba (/admin/realms/{realm}/...) y login de un usuario final."""

    def __init__(self):
        self._token, self._expires = None, 0.0
        self.http = requests.Session()

    # autenticación del administrador (token del realm master, renovado antes de vencer)
    def _auth(self):
        if time.monotonic() > self._expires - 10:
            raw = requests.post(f"{BASE_URL}/realms/master/protocol/openid-connect/token", timeout=TIMEOUT, data={
                "grant_type": "password", "client_id": "admin-cli",
                "username": ADMIN_USER, "password": ADMIN_PASSWORD})
            raw.raise_for_status()
            body = raw.json()
            self._token, self._expires = body["access_token"], time.monotonic() + body["expires_in"]
        return {"Authorization": f"Bearer {self._token}"}

    def call(self, method, path, **kwargs):
        url = f"{BASE_URL}/admin/realms/{REALM}{path}"
        return Response(self.http.request(method, url, headers=self._auth(), timeout=TIMEOUT, **kwargs))

    # F1/F2/F5/F6 organizaciones
    def create_org(self, name, alias=None, domains=(), description=None, enabled=None, **extra):
        body = {"name": name, "domains": [{"name": d} for d in domains], **extra}
        if alias is not None:
            body["alias"] = alias
        if description is not None:
            body["description"] = description
        if enabled is not None:
            body["enabled"] = enabled
        return self.call("POST", "/organizations", json=body)

    def org(self, org_id):
        return self.call("GET", f"/organizations/{org_id}")

    def update_org(self, org_id, **changes):
        current = self.org(org_id).body
        current.update(changes)
        return self.call("PUT", f"/organizations/{org_id}", json=current)

    def delete_org(self, org_id):
        return self.call("DELETE", f"/organizations/{org_id}")

    def orgs(self, search=None):
        params = {"first": 0, "max": 1000, "briefRepresentation": "false"}
        if search:
            params.update(search=search, exact="true")
        return self.call("GET", "/organizations", params=params).body

    def org_count(self):
        return self.call("GET", "/organizations/count").body

    def find_org(self, name):
        return next((o for o in self.orgs(name) if o["name"] == name), None)

    def new_org(self, unique, unique_domain, **kwargs):
        """Precondición: una organización recién creada (con un dominio propio); devuelve su id."""
        name = unique("org")
        response = self.create_org(name, domains=kwargs.pop("domains", [unique_domain()]), **kwargs)
        assert response.status == 201, f"precondición: no se pudo crear la organización ({response})"
        return response.created_id

    # usuarios del realm
    def create_user(self, username, email=None, password=PASSWORD):
        body = {"username": username, "email": email or f"{username}@users.test", "enabled": True,
                "emailVerified": True, "firstName": "Nombre", "lastName": "Prueba",
                "credentials": [{"type": "password", "value": password, "temporary": False}]}
        response = self.call("POST", "/users", json=body)
        assert response.status == 201, f"precondición: no se pudo crear el usuario ({response})"
        return response.created_id

    def user(self, user_id):
        return self.call("GET", f"/users/{user_id}")

    def users_by_email(self, email):
        return self.call("GET", "/users", params={"email": email, "exact": "true"}).body

    # F3 miembros
    def add_member(self, org_id, user_id):
        return self.call("POST", f"/organizations/{org_id}/members", json=user_id)

    def members(self, org_id):
        return self.call("GET", f"/organizations/{org_id}/members", params={"first": 0, "max": 1000}).body

    def member(self, org_id, user_id):
        return next((m for m in self.members(org_id) if m["id"] == user_id), None)

    def set_membership_type(self, org_id, user_id, membership_type):
        return self.call("PUT", f"/organizations/{org_id}/members/{user_id}/membership-type", json=membership_type)

    def remove_member(self, org_id, user_id):
        return self.call("DELETE", f"/organizations/{org_id}/members/{user_id}")

    # F4 invitaciones
    def invite(self, org_id, email, first_name=None, last_name=None):
        form = {"email": email}
        if first_name:
            form.update(firstName=first_name, lastName=last_name or "")
        return self.call("POST", f"/organizations/{org_id}/members/invite-user", data=form)

    def invite_existing(self, org_id, user_id):
        return self.call("POST", f"/organizations/{org_id}/members/invite-existing-user", data={"id": user_id})

    def invitations(self, org_id):
        response = self.call("GET", f"/organizations/{org_id}/invitations")
        assert response.status == 200, f"no se pudo listar invitaciones ({response})"
        return response.body

    def invitation_for(self, org_id, email):
        return next((i for i in self.invitations(org_id) if i["email"].lower() == email.lower()), None)

    def resend(self, org_id, invitation_id):
        return self.call("POST", f"/organizations/{org_id}/invitations/{invitation_id}/resend")

    def delete_invitation(self, org_id, invitation_id):
        return self.call("DELETE", f"/organizations/{org_id}/invitations/{invitation_id}")

    # el usuario final: ¿puede autenticarse en el realm? (FR-07, FR-13)
    @staticmethod
    def can_login(username, password=PASSWORD):
        raw = requests.post(f"{BASE_URL}/realms/{REALM}/protocol/openid-connect/token", timeout=TIMEOUT, data={
            "grant_type": "password", "client_id": LOGIN_CLIENT, "username": username, "password": password,
            "scope": "openid"})
        return raw.status_code == 200


@pytest.fixture(scope="session")
def api():
    return Api()


# --- Punto de observación: el buzón del servidor SMTP externo ------------------------------------

class Mailbox:
    """Lo que el sistema envió al servidor SMTP externo (Mailpit), filtrado por destinatario."""

    LINK = re.compile(r"https?://[^\s\"'<>]+")

    def sent_to(self, address):
        raw = requests.get(f"{MAIL_URL}/api/v1/search", params={"query": f'to:"{address}"'}, timeout=TIMEOUT)
        raw.raise_for_status()
        return raw.json().get("messages", [])

    def wait_for(self, address, count=1, timeout=15):
        """Espera una condición observable (llegaron `count` correos), no un tiempo fijo."""
        deadline = time.monotonic() + timeout
        messages = self.sent_to(address)
        while len(messages) < count and time.monotonic() < deadline:
            time.sleep(0.25)
            messages = self.sent_to(address)
        return messages

    def message(self, message_id):
        raw = requests.get(f"{MAIL_URL}/api/v1/message/{message_id}", timeout=TIMEOUT)
        raw.raise_for_status()
        return raw.json()

    def links(self, message_id):
        text = self.message(message_id).get("Text", "")
        return [link.rstrip(".,)") for link in self.LINK.findall(text)]

    def action_link(self, message_id):
        """El enlace de la invitación (login-actions/action-token o registro)."""
        return next(link for link in self.links(message_id) if "/realms/" in link)


@pytest.fixture(scope="session")
def mailbox():
    return Mailbox()


# --- Navegador (Selenium) ---------------------------------------------------------------------------

@pytest.fixture
def browser():
    options = webdriver.ChromeOptions()
    if os.environ.get("HEADED") != "1":
        options.add_argument("--headless=new")
    options.add_argument("--window-size=1400,1000")
    options.add_argument("--no-sandbox")
    options.add_argument("--disable-dev-shm-usage")
    # La Admin Console usa Web Crypto (PKCE). Fuera de localhost, Chrome solo la expone en un origen
    # seguro; dentro de la red de Compose el origen es http://keycloak:8080.
    options.add_argument(f"--unsafely-treat-insecure-origin-as-secure={BASE_URL}")
    if os.environ.get("CHROME_BINARY"):
        options.binary_location = os.environ["CHROME_BINARY"]
    service = Service(os.environ["CHROMEDRIVER"]) if os.environ.get("CHROMEDRIVER") else None
    driver = webdriver.Chrome(options=options, service=service)  # sin CHROMEDRIVER: Selenium Manager
    yield driver
    driver.quit()


@pytest.hookimpl(hookwrapper=True)
def pytest_runtest_makereport(item, call):
    report = (yield).get_result()
    # Evidencia de los tests de UI que fallan: captura de pantalla en results/<corrida>/
    if report.when == "call" and report.failed and "browser" in item.fixturenames:
        driver = item.funcargs.get("browser")
        if driver:
            folder = RESULTS_DIR / RUN_ID
            folder.mkdir(parents=True, exist_ok=True)
            driver.save_screenshot(str(folder / f"{item.name}.png"))
    _record_verdict(item, report)


# --- Matriz de trazabilidad: requisito -> tests -> veredictos --------------------------------------

VERDICTS = defaultdict(list)       # FR -> [(test_id, outcome)]
TESTS = []                         # (test_id, [FR], outcome, reason)


def _test_id(item):
    """ID del caso de diseño: el del parametrize (T05) o el prefijo del nombre (test_u1_... -> U1)."""
    callspec = getattr(item, "callspec", None)
    if callspec and callspec.id and re.match(r"^[TU]\d", callspec.id):
        return callspec.id
    match = re.match(r"test_([tu]\d+[a-z]?)_", item.name)
    return match.group(1).upper() if match else item.name


def _record_verdict(item, report):
    marker = item.get_closest_marker("fr")
    if marker and (report.when == "call" or report.skipped):
        outcome = "inconclusive" if report.skipped else report.outcome
        reason = ""
        if report.skipped and isinstance(report.longrepr, tuple):
            reason = report.longrepr[2]
        elif report.failed:
            crash = getattr(report.longrepr, "reprcrash", None)
            entries = getattr(getattr(report.longrepr, "reprtraceback", None), "reprentries", [])
            where = [e.reprfileloc for e in entries if getattr(e, "reprfileloc", None)
                     and Path(e.reprfileloc.path).name in ("pages.py", "conftest.py") or
                     getattr(e, "reprfileloc", None) and Path(e.reprfileloc.path).name.startswith("test_")]
            location = f"{Path(where[-1].path).name}:{where[-1].lineno} " if where else ""
            message = crash.message if crash else str(report.longrepr)
            reason = (location + " ".join(message.split()))[:300]
        TESTS.append((_test_id(item), list(marker.args), outcome, reason, item.nodeid))
        for requirement in marker.args:
            VERDICTS[requirement].append((_test_id(item), outcome))


def pytest_terminal_summary(terminalreporter):
    lines = []
    for requirement in sorted(VERDICTS):
        entries = VERDICTS[requirement]
        outcomes = [o for _, o in entries]
        counts = ", ".join(f"{outcomes.count(o)} {o}" for o in ("passed", "failed", "inconclusive") if o in outcomes)
        failed = [t for t, o in entries if o == "failed"]
        tail = f"   failed: {' '.join(failed)}" if failed else ""
        lines.append(f"{requirement}  {len(entries):>2} tests  {counts}{tail}")
    terminalreporter.section("traceability")
    for line in lines:
        terminalreporter.write_line(line)

    if TESTS:
        folder = RESULTS_DIR / RUN_ID
        folder.mkdir(parents=True, exist_ok=True)
        (folder / "trazabilidad.txt").write_text("\n".join(lines) + "\n", encoding="utf-8")
        verdict_word = {"passed": "PASS", "failed": "FAIL", "inconclusive": "INCONCLUSO"}
        rows = [f"{verdict_word[o]:<10} {tid:<6} {','.join(frs):<22} {node}" + (f"  | {why}" if why else "")
                for tid, frs, o, why, node in TESTS]
        (folder / "veredictos.txt").write_text("\n".join(rows) + "\n", encoding="utf-8")
        (folder / "veredictos.json").write_text(json.dumps(
            [{"id": t, "fr": f, "veredicto": o, "motivo": w, "test": n} for t, f, o, w, n in TESTS],
            ensure_ascii=False, indent=1), encoding="utf-8")
