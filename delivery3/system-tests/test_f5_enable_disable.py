"""F5 Habilitar y deshabilitar una organización: FR-13, por la Admin REST y el login del miembro.

Técnica: tabla de decisión.
    Condiciones: organización habilitada (S/N) x tipo de membresía (UNMANAGED/MANAGED)
    Acción:      el miembro puede autenticarse en el realm
        R1  S  UNMANAGED  -> sí
        R2  S  MANAGED    -> sí
        R3  N  UNMANAGED  -> sí   ("unmanaged members ... are still able to authenticate")
        R4  N  MANAGED    -> no   ("the organization members cannot authenticate")
"""
import pytest

from conftest import new_suffix


@pytest.fixture
def member_of(api, unique, unique_domain):
    def make(membership_type, enabled):
        org_id = api.new_org(unique, unique_domain)
        username = unique("miembro")
        user_id = api.create_user(username)
        assert api.add_member(org_id, user_id).status == 201
        if membership_type == "MANAGED":
            assert api.set_membership_type(org_id, user_id, "MANAGED").status in (200, 204)
        if not enabled:
            assert api.update_org(org_id, enabled=False).status == 204
        return org_id, user_id, username
    return make


@pytest.mark.fr("FR-13")
@pytest.mark.parametrize("enabled, membership_type, can_login", [
    (True, "UNMANAGED", True),     # T38 R1
    (True, "MANAGED", True),       # T39 R2
    (False, "UNMANAGED", True),    # T40 R3
    (False, "MANAGED", False),     # T41 R4
], ids=["T38", "T39", "T40", "T41"])
def test_who_can_authenticate(api, member_of, enabled, membership_type, can_login):
    _, _, username = member_of(membership_type, enabled)
    assert api.can_login(username) is can_login


@pytest.mark.fr("FR-13")
def test_t42_a_disabled_org_can_still_be_managed(api, member_of):
    org_id, user_id, _ = member_of("UNMANAGED", enabled=False)
    assert api.update_org(org_id, description="sigue siendo gestionable").status == 204
    org = api.org(org_id).body
    assert (org["enabled"], org["description"]) == (False, "sigue siendo gestionable")
    assert api.member(org_id, user_id) is not None


@pytest.mark.fr("FR-13")
def test_t43_enabling_again_restores_the_managed_member(api, member_of):
    org_id, _, username = member_of("MANAGED", enabled=False)
    assert not api.can_login(username)
    assert api.update_org(org_id, enabled=True).status == 204
    assert api.can_login(username)


@pytest.mark.fr("FR-13", "FR-10")
def test_t44_a_disabled_org_cannot_invite(api, mailbox, member_of):
    org_id, _, _ = member_of("UNMANAGED", enabled=False)
    email = f"desactivada-{new_suffix()}@invitados.test"
    response = api.invite(org_id, email)
    assert 400 <= response.status < 500 and response.error
    assert api.invitations(org_id) == [] and mailbox.sent_to(email) == []
