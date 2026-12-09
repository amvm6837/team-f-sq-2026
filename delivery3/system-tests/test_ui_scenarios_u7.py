"""U7 (FR-12): una cuenta existente acepta una invitacion."""
import pytest

from conftest import BASE_URL
from pages import InvitationLink


@pytest.mark.ui
@pytest.mark.fr("FR-12")
def test_u7_an_existing_user_confirms_the_invitation(
    browser, api, mailbox, unique, unique_domain
):  
    # Se crea una organización nueva
    org_id = api.new_org(unique, unique_domain)
    org_name = api.org(org_id).body["name"]
    # Se crea un usuario
    username = unique("ui-invitado-existente")
    email = f"{username}@invitados.test"
    user_id = api.create_user(username, email=email)
    #Se genera una invitación al usuario
    response = api.invite_existing(org_id, user_id)
    assert response.status == 204, response
    messages = mailbox.wait_for(email)
    assert len(messages) == 1

    invitation = InvitationLink(browser, BASE_URL).open(
        mailbox.action_link(messages[0]["ID"])
    )
    assert org_name in invitation.confirmation_message()
    assert api.member(org_id, user_id) is None
    assert api.invitation_for(org_id, email) is not None
    # se acepta la invitación
    invitation.confirm_membership()
    # se verifica que el usuario es miembro de la organización
    assert [member["id"] for member in api.members(org_id)] == [user_id]
    assert [user["id"] for user in api.users_by_email(email)] == [user_id]
    assert api.invitation_for(org_id, email) is None
