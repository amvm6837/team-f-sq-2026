# REQ-04: intercambiar 404 y 403 en OrganizationsResource.get(orgId) cuando la org no existe.
# Esperado: fallan DT-5.1 (esperaba 404) y DT-5.2 (esperaba 403).
REEMPLAZOS = [
    ("""            throw (auth.orgs().canQuery()) ?\r
                    ErrorResponse.error("Organization not found.", Response.Status.NOT_FOUND) :\r
                    new ForbiddenException();""",
     """            throw (auth.orgs().canQuery()) ?\r
                    new ForbiddenException() :\r
                    ErrorResponse.error("Organization not found.", Response.Status.NOT_FOUND);"""),
]
