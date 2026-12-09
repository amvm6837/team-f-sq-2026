"""F2 Gestionar los dominios de una organización: FR-04, FR-05, FR-06, por la Admin REST."""
import pytest

from conftest import new_suffix

REJECTED = (400, 409)


@pytest.mark.fr("FR-04")
def test_t16_a_domain_cannot_be_shared_by_two_orgs(api, unique, unique_domain):
    domain = unique_domain("compartido")
    assert api.create_org(unique("duena"), domains=[domain]).status == 201
    name, before = unique("intrusa"), api.org_count()
    response = api.create_org(name, domains=[domain])
    assert response.status in REJECTED and response.error
    assert api.find_org(name) is None and api.org_count() == before


@pytest.mark.fr("FR-04", "FR-05")
def test_t17_the_same_domain_in_other_case_is_the_same_domain(api, unique, unique_domain):
    domain = unique_domain("mayus")
    assert api.create_org(unique("duena"), domains=[domain]).status == 201
    name, before = unique("intrusa"), api.org_count()
    response = api.create_org(name, domains=[domain.upper()])
    assert response.status in REJECTED and response.error
    assert api.find_org(name) is None and api.org_count() == before

@pytest.mark.fr("FR-04")
def test_t49_editing_an_org_cannot_assign_another_orgs_domain(api, unique, unique_domain):
    # Se crean dos organizaciones con dominios distintos
    occupied_domain = unique_domain("ocupado")
    original_domain = unique_domain("original")
    owner_id = api.new_org(unique, unique_domain, domains=[occupied_domain])
    edited_id = api.new_org(unique, unique_domain, domains=[original_domain])
    # Se actualiza una de las organizaciones con el dominio de la otra
    response = api.update_org(edited_id, domains=[{"name": occupied_domain}])
    # La actualización se debe rechazar
    assert response.status in REJECTED and response.error, response
    # Las organizaciones deben conservar sus dominios anteriores.
    assert [d["name"] for d in api.org(edited_id).body["domains"]] == [original_domain]
    assert [d["name"] for d in api.org(owner_id).body["domains"]] == [occupied_domain]

@pytest.mark.fr("FR-05")
def test_t18_domains_are_stored_in_lowercase(api, unique):
    domain = f"Acme-{new_suffix()}.Example.TEST"
    response = api.create_org(unique("minus"), domains=[domain])
    assert response.status == 201
    assert [d["name"] for d in api.org(response.created_id).body["domains"]] == [domain.lower()]


# Partición de equivalencia + valores límite sobre la forma del dominio (FR-06):
# comodín válido con 2 partes base (límite inferior) / sobre un TLD solo (1 parte) / comodín en medio /
# dos comodines / 10 partes (límite superior) / 11 partes, en dominios exactos y con comodín.
# Con comodín se evita la ambigüedad de si el '*' cuenta como parte: 9 base (≤10 en ambos casos) y
# 11 base (>10 en ambos casos).
def _parts(count, s):
    return ".".join([f"p{i}" for i in range(count - 2)] + [f"d{s}", "test"])


@pytest.mark.fr("FR-06")
@pytest.mark.parametrize("domain_template, accepted", [
    ("*.d{s}.test", True),                 # T19 comodín con 2 partes base: límite válido
    ("*.test", False),                     # T20 comodín sobre un TLD solo (1 parte base)
    ("sub.*.d{s}.test", False),            # T21 comodín que no está al inicio
    ("*.*.d{s}.test", False),              # T22 comodín repetido
    ("10", True),                          # T23 10 partes: límite superior
    ("11", False),                         # T24 11 partes: sobre el límite
    ("*9", True),                          # T24b comodín + 9 partes base (10 con el '*'): válido
    ("*11", False),                        # T24c comodín + 11 partes base: sobre el límite
], ids=["T19", "T20", "T21", "T22", "T23", "T24", "T24b", "T24c"])
def test_domain_shape_rules(api, unique, domain_template, accepted):
    s = new_suffix()
    if domain_template.lstrip("*").isdigit():
        count = int(domain_template.lstrip("*"))
        domain = ("*." if domain_template.startswith("*") else "") + _parts(count, s)
    else:
        domain = domain_template.format(s=s)
    name, before = unique("forma"), api.org_count()
    response = api.create_org(name, domains=[domain])
    if accepted:
        assert response.status == 201, response
        assert [d["name"] for d in api.org(response.created_id).body["domains"]] == [domain]
    else:
        assert response.status in REJECTED and response.error, f"{domain!r} debía rechazarse: {response}"
        assert api.find_org(name) is None and api.org_count() == before
