"""F1 Crear una organización: FR-01, FR-02, FR-03, por la interfaz de aplicación (Admin REST).

Oráculo de "se rechaza y no se crea nada" (FR-02, FR-03): respuesta 4xx de rechazo (400/409) con un
mensaje de error, y el sistema no lista ninguna organización con ese nombre. El código exacto no está
especificado en la documentación, así que el test acepta ambos (ver evidence/requisitos-REQ-02.md).
"""
import pytest

from conftest import new_suffix

REJECTED = (400, 409)


def assert_rejected_and_nothing_created(api, response, name, before):
    assert response.status in REJECTED, f"se esperaba un rechazo, se obtuvo {response}"
    assert response.error, f"el rechazo debe llevar un mensaje: {response}"
    assert api.find_org(name) is None
    assert api.org_count() == before


@pytest.mark.fr("FR-01", "FR-03")
def test_t01_name_only_creates_an_enabled_org_with_alias_from_name(api, unique):
    name = unique("acme")
    response = api.create_org(name)
    assert response.status == 201
    org = api.org(response.created_id).body
    assert (org["name"], org["alias"], org["enabled"]) == (name, name, True)
    assert api.find_org(name)["id"] == response.created_id                # aparece en la lista


@pytest.mark.fr("FR-01")
def test_t02_every_optional_field_is_stored(api, unique, unique_domain):
    name, alias, domain = unique("Acme Corp"), unique("acme"), unique_domain()
    response = api.create_org(name, alias=alias, domains=[domain], description="Proveedor principal")
    assert response.status == 201
    org = api.org(response.created_id).body
    assert (org["name"], org["alias"], org["description"]) == (name, alias, "Proveedor principal")
    assert [d["name"] for d in org["domains"]] == [domain]


@pytest.mark.fr("FR-02")
@pytest.mark.parametrize("name", ["", "   "], ids=["T03", "T04"])   # vacío / en blanco
def test_blank_names_are_rejected(api, name):
    before = api.org_count()
    response = api.create_org(name, alias=f"alias-{new_suffix()}")
    assert response.status in REJECTED and response.error
    assert api.org_count() == before


@pytest.mark.fr("FR-02")
def test_t05_a_duplicated_name_is_rejected(api, unique):
    name = unique("dup")
    assert api.create_org(name).status == 201
    before = api.org_count()
    response = api.create_org(name, alias=unique("otro-alias"))
    assert response.status in REJECTED and response.error
    assert api.org_count() == before
    assert len([o for o in api.orgs(name) if o["name"] == name]) == 1


# Partición de equivalencia del alias (FR-03): clases inválidas (espacio ASCII, control, barra
# invertida, '*' reservado) y válidas ('*' dentro, '/' y ':', Unicode por compatibilidad).
@pytest.mark.fr("FR-03")
@pytest.mark.parametrize("alias_template, accepted", [
    ("acme corp-{s}", False),     # T06 espacio ASCII
    ("acme\\corp-{s}", False),    # T07 barra invertida
    ("acme\tcorp-{s}", False),    # T08 carácter de control
    ("*", False),                 # T09 '*' solo: reservado
    ("acme*corp-{s}", True),      # T10 '*' dentro del alias
    ("acme/corp:eu-{s}", True),   # T11 '/' y ':' permitidos
    ("ácme-ñandú-{s}", True),     # T12 Unicode (compatibilidad)
], ids=["T06", "T07", "T08", "T09", "T10", "T11", "T12"])
def test_alias_characters(api, unique, alias_template, accepted):
    name = unique("alias")
    alias = alias_template.format(s=name[-8:])
    before = api.org_count()
    response = api.create_org(name, alias=alias)
    if accepted:
        assert response.status == 201, response
        assert api.org(response.created_id).body["alias"] == alias
    else:
        assert_rejected_and_nothing_created(api, response, name, before)


@pytest.mark.fr("FR-03")
def test_t13_a_name_with_forbidden_characters_needs_an_alias(api, unique):
    name = unique("Acme Corp")              # tiene un espacio: no sirve como alias
    before = api.org_count()
    response = api.create_org(name)         # sin alias
    assert_rejected_and_nothing_created(api, response, name, before)


@pytest.mark.fr("FR-03")
def test_t14_a_duplicated_alias_is_rejected(api, unique):
    alias = unique("alias-dup")
    assert api.create_org(unique("uno"), alias=alias).status == 201
    name = unique("dos")
    before = api.org_count()
    response = api.create_org(name, alias=alias)
    assert_rejected_and_nothing_created(api, response, name, before)


@pytest.mark.fr("FR-03")
def test_t15_the_alias_cannot_be_changed(api, unique, unique_domain):
    org_id = api.new_org(unique, unique_domain)
    alias = api.org(org_id).body["alias"]
    response = api.update_org(org_id, alias=unique("nuevo-alias"))
    assert response.status in REJECTED and response.error
    assert api.org(org_id).body["alias"] == alias
