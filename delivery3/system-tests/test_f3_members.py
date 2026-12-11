"""F3 Gestionar los miembros de una organización: FR-07, FR-08, FR-09, por la Admin REST.

Técnica: transición de estados de la membresía de un usuario en una organización:
    SIN_MEMBRESIA --agregar--> UNMANAGED <--cambiar tipo--> MANAGED
    UNMANAGED --quitar--> SIN_MEMBRESIA (el usuario sigue en el realm)
    MANAGED   --quitar--> (el usuario ya no existe en el realm)
"""
import uuid

import pytest

REJECTED = (400, 404, 409)


@pytest.fixture
def org_and_user(api, unique, unique_domain):
    org_id = api.new_org(unique, unique_domain)
    username = unique("user")
    return org_id, api.create_user(username), username


@pytest.mark.fr("FR-07")
def test_t25_an_existing_user_becomes_an_unmanaged_member(api, org_and_user):
    org_id, user_id, username = org_and_user
    response = api.add_member(org_id, user_id)
    assert response.status == 201
    assert api.member(org_id, user_id)["membershipType"] == "UNMANAGED"
    assert api.can_login(username)                    # sigue pudiendo autenticarse en el realm


@pytest.mark.fr("FR-07")
def test_t26_adding_the_same_member_twice_is_rejected(api, org_and_user):
    org_id, user_id, _ = org_and_user
    assert api.add_member(org_id, user_id).status == 201
    response = api.add_member(org_id, user_id)
    assert response.status in REJECTED
    assert [m["id"] for m in api.members(org_id)] == [user_id]


@pytest.mark.fr("FR-07")
def test_t27_a_user_that_does_not_exist_cannot_be_added(api, org_and_user):
    org_id, _, _ = org_and_user
    response = api.add_member(org_id, str(uuid.uuid4()))
    assert response.status in REJECTED
    assert api.members(org_id) == []


@pytest.mark.fr("FR-08")
def test_t28_removing_an_unmanaged_member_keeps_the_user(api, org_and_user):
    org_id, user_id, username = org_and_user
    api.add_member(org_id, user_id)
    assert api.remove_member(org_id, user_id).status == 204
    assert api.member(org_id, user_id) is None
    assert api.user(user_id).status == 200 and api.can_login(username)


@pytest.mark.fr("FR-09")
def test_t29_unmanaged_to_managed(api, org_and_user):
    org_id, user_id, _ = org_and_user
    api.add_member(org_id, user_id)
    assert api.set_membership_type(org_id, user_id, "MANAGED").status in (200, 204)
    assert api.member(org_id, user_id)["membershipType"] == "MANAGED"


@pytest.mark.fr("FR-09")
def test_t30_managed_to_unmanaged(api, org_and_user):
    org_id, user_id, _ = org_and_user
    api.add_member(org_id, user_id)
    api.set_membership_type(org_id, user_id, "MANAGED")
    assert api.set_membership_type(org_id, user_id, "UNMANAGED").status in (200, 204)
    assert api.member(org_id, user_id)["membershipType"] == "UNMANAGED"


@pytest.mark.fr("FR-08", "FR-09")
def test_t31_removing_a_managed_member_removes_the_user(api, org_and_user):
    org_id, user_id, username = org_and_user
    api.add_member(org_id, user_id)
    api.set_membership_type(org_id, user_id, "MANAGED")
    assert api.remove_member(org_id, user_id).status == 204
    assert api.member(org_id, user_id) is None
    assert api.user(user_id).status == 404 and not api.can_login(username)


@pytest.mark.fr("FR-09")
def test_t32_an_unknown_membership_type_is_rejected(api, org_and_user):
    org_id, user_id, _ = org_and_user
    api.add_member(org_id, user_id)
    response = api.set_membership_type(org_id, user_id, "OWNER")
    assert response.status in REJECTED
    assert api.member(org_id, user_id)["membershipType"] == "UNMANAGED"
