"""F6 Eliminar una organización: FR-14, por la Admin REST.

Técnica: tabla de decisión sobre el tipo de membresía de cada miembro al borrar la organización.
        R1  UNMANAGED -> el usuario sigue en el realm y puede autenticarse
        R2  MANAGED   -> el usuario se borra del realm
"""
import uuid

import pytest


@pytest.mark.fr("FR-14")
def test_t45_a_deleted_org_is_gone(api, unique, unique_domain):
    org_id = api.new_org(unique, unique_domain)
    name = api.org(org_id).body["name"]
    assert api.delete_org(org_id).status == 204
    assert api.org(org_id).status == 404 and api.find_org(name) is None


@pytest.mark.fr("FR-14")
@pytest.mark.parametrize("membership_type, user_remains", [
    ("UNMANAGED", True),           # T46 R1
    ("MANAGED", False),            # T47 R2
], ids=["T46", "T47"])
def test_what_happens_to_members(api, unique, unique_domain, membership_type, user_remains):
    org_id = api.new_org(unique, unique_domain)
    username = unique("miembro")
    user_id = api.create_user(username)
    api.add_member(org_id, user_id)
    api.set_membership_type(org_id, user_id, membership_type)
    assert api.delete_org(org_id).status == 204
    assert (api.user(user_id).status == 200) is user_remains
    assert api.can_login(username) is user_remains


@pytest.mark.fr("FR-14")
def test_t48_deleting_an_org_that_does_not_exist(api):
    before = api.org_count()
    assert api.delete_org(str(uuid.uuid4())).status == 404
    assert api.org_count() == before
