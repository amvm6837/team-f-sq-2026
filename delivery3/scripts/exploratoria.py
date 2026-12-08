"""REQ-08 — Sesión exploratoria (Lab 3 §6), registrada para que sea reproducible.

Charter: explorar la creación de organizaciones (nombres, alias, dominios) y de invitaciones con
entradas inusuales, para descubrir comportamiento que FR-01 a FR-14 NO especifican.

Cada sonda registra: qué se hizo y qué se observó. Lo esperado y la clasificación (defecto del sistema,
hueco de los requisitos o aceptable) se escriben a mano en evidence/exploratoria-REQ-08.md, porque es un
juicio, no una salida del sistema. No es un test: no da veredictos.

    docker compose --profile tests run --rm -T --entrypoint python system-tests ../scripts/exploratoria.py
"""
import json
import os
import sys
from datetime import datetime
from pathlib import Path
from zoneinfo import ZoneInfo

sys.path.insert(0, "/workspace/system-tests")
from conftest import Api, Mailbox, new_suffix  # noqa: E402

api, mail = Api(), Mailbox()
OBS = []


def probe(pid, did, action):
    try:
        observed = action()
    except Exception as error:  # una sonda que rompe también es una observación
        observed = f"EXCEPCIÓN {type(error).__name__}: {error}"
    OBS.append({"id": pid, "hice": did, "observe": observed})
    print(f"{pid}: {did}\n    -> {observed}")


def create(name, **kw):
    r = api.create_org(name, **kw)
    stored = api.org(r.created_id).body if r.status == 201 else None
    return {"status": r.status, "error": r.error,
            "guardado": {k: stored[k] for k in ("name", "alias", "domains")} if stored else None}


s = new_suffix
probe("X01", "nombre con HTML/JS y alias explícito",
      lambda: create(f"<b>Acme</b><script>alert(1)</script>-{s()}", alias=f"html-{s()}"))
base = f"Mayus-{s()}"
probe("X02", "dos nombres que solo difieren en mayúsculas", lambda: [create(base), create(base.lower())])
probe("X03", "nombre con espacios al inicio y al final", lambda: create(f"  espacios-{s()}  ", alias=f"esp-{s()}"))
probe("X04", "nombre de 255 caracteres", lambda: create("n" * 247 + s(), alias=f"n255-{s()}")["status"])
probe("X05", "nombre de 256 caracteres", lambda: create("n" * 248 + s(), alias=f"n256-{s()}"))
alias = f"Alias-{s()}"
probe("X06", "dos alias que solo difieren en mayúsculas",
      lambda: [create(f"a1-{s()}", alias=alias)["status"], create(f"a2-{s()}", alias=alias.lower())])
probe("X07", "dominio con punto final", lambda: create(f"punto-{s()}", domains=[f"d{s()}.test."]))
probe("X08", "dominio de una sola parte (localhost)", lambda: create(f"uno-{s()}", domains=["localhost"]))
probe("X09", "dominio con puerto", lambda: create(f"puerto-{s()}", domains=[f"d{s()}.test:8080"]))
probe("X10", "dominio internacionalizado (Unicode)", lambda: create(f"idn-{s()}", domains=[f"ñandú-{s()}.test"]))
probe("X11", "dominio con espacio en medio", lambda: create(f"espdom-{s()}", domains=[f"d{s()} x.test"]))
d = f"dup{s()}.test"
probe("X12", "el mismo dominio dos veces en la misma organización (distinto caso)",
      lambda: create(f"dupdom-{s()}", domains=[d, d.upper()]))
probe("X13", "dominio vacío", lambda: create(f"vacio-{s()}", domains=[""]))


def invite_twice():
    org = api.new_org(lambda t: f"{t}-{s()}", lambda: f"inv{s()}.test")
    email = f"dos-veces-{s()}@x.test"
    first, second = api.invite(org, email).status, api.invite(org, email)
    return {"1ra": first, "2da": second.status, "error": second.error,
            "invitaciones": len(api.invitations(org)), "correos": len(mail.wait_for(email, 2, timeout=5))}


probe("X14", "invitar dos veces el mismo correo", invite_twice)


def invite_member():
    org = api.new_org(lambda t: f"{t}-{s()}", lambda: f"mem{s()}.test")
    user = f"ya-miembro-{s()}"
    uid = api.create_user(user)
    api.add_member(org, uid)
    r = api.invite(org, f"{user}@users.test")
    return {"status": r.status, "error": r.error, "invitaciones": len(api.invitations(org))}


probe("X15", "invitar por correo a quien ya es miembro", invite_member)
probe("X16", "invitar con el correo en MAYÚSCULAS", lambda: (lambda org, e: {
    "status": api.invite(org, e).status, "guardado": [i["email"] for i in api.invitations(org)],
    "correos_a_minusculas": len(mail.wait_for(e.lower(), 1, timeout=5))})(
    api.new_org(lambda t: f"{t}-{s()}", lambda: f"may{s()}.test"), f"MAYUS-{s()}@X.TEST"))



# --- Sondas con navegador (lo que ve la persona) -------------------------------------------------
from selenium import webdriver  # noqa: E402
from selenium.webdriver.chrome.service import Service  # noqa: E402
from selenium.webdriver.common.by import By  # noqa: E402
from selenium.webdriver.support import expected_conditions as EC  # noqa: E402
from selenium.webdriver.support.ui import WebDriverWait  # noqa: E402

from conftest import BASE_URL, PASSWORD, REALM  # noqa: E402
from pages import InvitationLink  # noqa: E402

options = webdriver.ChromeOptions()
for arg in ("--headless=new", "--no-sandbox", "--disable-dev-shm-usage", f"--unsafely-treat-insecure-origin-as-secure={BASE_URL}"):
    options.add_argument(arg)
options.binary_location = os.environ["CHROME_BINARY"]
driver = webdriver.Chrome(options=options, service=Service(os.environ["CHROMEDRIVER"]))


def registration_disabled():
    realm_url = "/admin/realms/{0}".format(REALM)
    api.http.put(BASE_URL + realm_url, headers=api._auth(), json={"registrationAllowed": False}, timeout=15)
    try:
        org = api.new_org(lambda t: f"{t}-{s()}", lambda: f"reg{s()}.test")
        email = f"sin-registro-{s()}@x.test"
        api.invite(org, email)
        link = InvitationLink(driver, BASE_URL).open(mail.action_link(mail.wait_for(email)[0]["ID"]))
        shown = link.shows_registration()
        url = link.register(f"sin-registro-{s()}", PASSWORD) if shown else None
        return {"registrationAllowed": False, "formulario_registro": shown, "url_final": url,
                "miembros": len(api.members(org))}
    finally:
        api.http.put(BASE_URL + realm_url, headers=api._auth(), json={"registrationAllowed": True}, timeout=15)


def disabled_message_before_password():
    org = api.new_org(lambda t: f"{t}-{s()}", lambda: f"dis{s()}.test")
    user = f"gestionado-{s()}"
    uid = api.create_user(user)
    api.add_member(org, uid)
    api.set_membership_type(org, uid, "MANAGED")
    api.update_org(org, enabled=False)
    driver.delete_all_cookies()
    driver.get(f"{BASE_URL}/realms/{REALM}/account")
    WebDriverWait(driver, 20).until(lambda d: d.find_elements(By.ID, "username"))[0].send_keys(user)
    button = driver.find_element(By.ID, "kc-login")
    button.click()
    WebDriverWait(driver, 20).until(EC.staleness_of(button))
    return {"pidio_contrasena": bool(driver.find_elements(By.ID, "password")),
            "mensaje": " ".join(e.text for e in driver.find_elements(By.ID, "kc-error-message"))}


try:
    probe("X17", "registrarse por una invitación con el registro del realm deshabilitado", registration_disabled)
    probe("X18", "login de un miembro gestionado de una organización deshabilitada: solo el usuario, sin contraseña",
          disabled_message_before_password)
finally:
    driver.quit()

folder = Path(os.environ.get("RESULTS_DIR", "/workspace/results")) / f"exploratoria-{datetime.now(ZoneInfo('America/Bogota')):%Y%m%d-%H%M%S}"
folder.mkdir(parents=True, exist_ok=True)
(folder / "observaciones.json").write_text(json.dumps(OBS, ensure_ascii=False, indent=1), encoding="utf-8")
print(f"\nObservaciones: {folder}")
