"""Escenarios de extremo a extremo por la interfaz de usuario (Selenium): pocos, y solo los flujos
representativos (Lab 3 §5.2). La amplitud está en los tests de API.

    U1  F1+F2  curso principal: el administrador crea una organización desde la Admin Console
    U2  F1     curso de excepción: nombre duplicado -> mensaje de error y nada se crea
    U3  F4->F3 ESCENARIO ENCADENADO A: invitar -> correo -> la persona se registra por el enlace ->
               es miembro y la invitación desaparece
    U4  F3->F5->F6 ESCENARIO ENCADENADO B: agregar un usuario como miembro -> deshabilitar la
               organización -> el miembro gestionado no puede entrar -> eliminar la organización ->
               su cuenta ya no existe
    U5  F4     curso de excepción: un enlace de una invitación eliminada ya no sirve
    U6  F4     curso de excepción: la persona invitada intenta registrarse con OTRO correo
"""
import pytest

from conftest import ADMIN_PASSWORD, ADMIN_USER, BASE_URL, PASSWORD, REALM, new_suffix
from pages import AdminConsole, InvitationLink, RealmLogin

SAVED = "Organization successfully saved."


@pytest.fixture
def console(browser):
    return AdminConsole(browser, BASE_URL, REALM).login(ADMIN_USER, ADMIN_PASSWORD)


@pytest.mark.ui
@pytest.mark.fr("FR-01", "FR-05")
def test_u1_an_admin_creates_an_organization(console, api, unique):          # curso principal
    name = unique("ui-acme")
    domain = f"UI-{new_suffix()}.Example.TEST"
    assert console.create(name, [domain], "Creada desde la Admin Console") == SAVED
    row = console.row(name)
    assert row is not None and domain.lower() in row                        # en la lista, en minúsculas
    org = api.find_org(name)
    assert (org["enabled"], org["description"]) == (True, "Creada desde la Admin Console")


@pytest.mark.ui
@pytest.mark.fr("FR-02")
def test_u2_a_duplicated_name_shows_an_error(console, api, unique):           # curso de excepción
    name = unique("ui-dup")
    assert api.create_org(name).status == 201
    message = console.create(name)
    assert message != SAVED and message.strip()                             # un mensaje de error visible
    assert len([o for o in api.orgs(name) if o["name"] == name]) == 1       # y nada se creó


@pytest.mark.ui
@pytest.mark.fr("FR-10", "FR-12", "FR-07")
def test_u3_an_invited_person_registers_and_becomes_a_member(console, browser, api, mailbox, unique, unique_domain):
    org_id = api.new_org(unique, unique_domain)
    name = api.org(org_id).body["name"]
    email = f"ui-invitada-{new_suffix()}@invitados.test"

    org_page = console.open_org(name)
    assert "sent" in org_page.invite(email, "Ana", "Invitada").lower()
    assert any(email in row and "Pending" in row for row in org_page.invitations())

    messages = mailbox.wait_for(email)                                      # el sistema externo recibió 1 correo
    assert len(messages) == 1
    link = InvitationLink(browser, BASE_URL).open(mailbox.action_link(messages[0]["ID"]))
    assert link.shows_registration()
    assert link.email_field()[0] == email                                   # propone el correo invitado
    username = unique("ui-invitada")
    final_url = link.register(username, PASSWORD)
    assert "/account" in final_url

    admin = AdminConsole(browser, BASE_URL, REALM).login(ADMIN_USER, ADMIN_PASSWORD)
    org_page = admin.open_org(name)
    assert any(username in row for row in org_page.members())               # es miembro
    assert not any(email in row for row in org_page.invitations())          # la invitación desapareció


@pytest.mark.ui
@pytest.mark.fr("FR-07", "FR-13", "FR-14")
def test_u4_disabling_and_deleting_an_org_locks_out_its_managed_member(console, browser, api, unique, unique_domain):
    org_id = api.new_org(unique, unique_domain)
    name = api.org(org_id).body["name"]
    username = unique("ui-miembro")
    user_id = api.create_user(username)

    org_page = console.open_org(name)
    assert "added" in org_page.add_realm_user(username).lower()
    assert any(username in row for row in org_page.members())
    assert api.set_membership_type(org_id, user_id, "MANAGED").status in (200, 204)  # cuenta federada por la org

    login = RealmLogin(browser, BASE_URL, REALM)
    assert login.login(username, PASSWORD)[0]                               # habilitada: entra

    org_page = AdminConsole(browser, BASE_URL, REALM).login(ADMIN_USER, ADMIN_PASSWORD).open_org(name)
    org_page.set_enabled(False)
    assert api.org(org_id).body["enabled"] is False
    entered, message = login.login(username, PASSWORD)
    assert not entered and message                                          # deshabilitada: no entra, con mensaje

    org_page = AdminConsole(browser, BASE_URL, REALM).login(ADMIN_USER, ADMIN_PASSWORD).open_org(name)
    org_page.delete()
    assert api.org(org_id).status == 404
    assert api.user(user_id).status == 404                                  # el miembro gestionado se borró
    assert not login.login(username, PASSWORD)[0]


@pytest.mark.ui
@pytest.mark.fr("FR-11")
def test_u5_the_link_of_a_deleted_invitation_no_longer_works(browser, api, mailbox, unique, unique_domain):
    org_id = api.new_org(unique, unique_domain)
    email = f"ui-revocada-{new_suffix()}@invitados.test"
    api.invite(org_id, email)
    messages = mailbox.wait_for(email)
    api.delete_invitation(org_id, api.invitation_for(org_id, email)["id"])

    link = InvitationLink(browser, BASE_URL).open(mailbox.action_link(messages[0]["ID"]))
    assert not link.shows_registration()
    assert api.users_by_email(email) == [] and api.members(org_id) == []


@pytest.mark.ui
@pytest.mark.fr("FR-12")
def test_u6_the_invited_person_must_register_with_the_invited_email(browser, api, mailbox, unique, unique_domain):
    org_id = api.new_org(unique, unique_domain)
    email = f"ui-obligada-{new_suffix()}@invitados.test"
    other = f"ui-otra-{new_suffix()}@otro-dominio.test"
    api.invite(org_id, email)
    messages = mailbox.wait_for(email)

    link = InvitationLink(browser, BASE_URL).open(mailbox.action_link(messages[0]["ID"]))
    link.change_email(other)
    link.submit_registration(unique("ui-otra"), PASSWORD)
    assert link.shows_registration() and link.errors()                      # sigue en el registro, con un error
    assert api.users_by_email(other) == [] and api.members(org_id) == []    # y no se creó nada
