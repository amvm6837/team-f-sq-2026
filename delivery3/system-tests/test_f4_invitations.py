"""F4 Invitar miembros por correo: FR-10, FR-11, por la Admin REST, observando el sistema externo.

Un correo enviado al servidor SMTP de la organización es una salida del sistema (Lab 3 §3.1): el
oráculo es el buzón de Mailpit, filtrado por la dirección única del test. La aceptación de la
invitación (FR-12) necesita un navegador: está en test_ui_scenarios.py (U3, U5).
"""
import pytest

from conftest import REALM, new_suffix


def new_email(label="invitado"):
    return f"{label}-{new_suffix()}@invitados.test"


@pytest.mark.fr("FR-10")
def test_t33_inviting_sends_one_email_with_a_link_and_leaves_a_pending_invitation(api, mailbox, unique, unique_domain):
    org_id, email = api.new_org(unique, unique_domain), new_email()
    assert api.invite(org_id, email, "Ana", "Pérez").status == 204
    messages = mailbox.wait_for(email)
    assert len(messages) == 1
    assert f"/realms/{REALM}/" in mailbox.action_link(messages[0]["ID"])
    invitation = api.invitation_for(org_id, email)
    assert invitation and invitation["status"] == "PENDING"


@pytest.mark.fr("FR-10")
@pytest.mark.parametrize("email", ["", "no-es-un-correo"], ids=["T34", "T34b"])
def test_an_invalid_email_is_rejected_and_nothing_is_sent(api, mailbox, unique, unique_domain, email):
    org_id = api.new_org(unique, unique_domain)
    response = api.invite(org_id, email)
    assert 400 <= response.status < 500 and response.error
    assert api.invitations(org_id) == []
    if email:
        assert mailbox.sent_to(email) == []


@pytest.mark.fr("FR-11")
def test_t35_resending_sends_a_new_email_for_the_same_invitation(api, mailbox, unique, unique_domain):
    org_id, email = api.new_org(unique, unique_domain), new_email()
    api.invite(org_id, email)
    mailbox.wait_for(email)
    invitation = api.invitation_for(org_id, email)
    assert api.resend(org_id, invitation["id"]).status in (200, 204)
    assert len(mailbox.wait_for(email, count=2)) == 2
    assert [i["email"] for i in api.invitations(org_id)] == [email]


@pytest.mark.fr("FR-11")
def test_t36_a_deleted_invitation_is_no_longer_listed(api, mailbox, unique, unique_domain):
    org_id, email = api.new_org(unique, unique_domain), new_email()
    api.invite(org_id, email)
    invitation = api.invitation_for(org_id, email)
    assert api.delete_invitation(org_id, invitation["id"]).status == 204
    assert api.invitation_for(org_id, email) is None


@pytest.mark.fr("FR-10")
def test_t37_inviting_an_existing_user_emails_that_user(api, mailbox, unique, unique_domain):
    org_id, username = api.new_org(unique, unique_domain), unique("existente")
    email = f"{username}@users.test"
    user_id = api.create_user(username, email)
    assert api.invite_existing(org_id, user_id).status == 204
    messages = mailbox.wait_for(email)
    assert len(messages) == 1
    assert api.member(org_id, user_id) is None          # invitar no es agregar: falta que acepte
