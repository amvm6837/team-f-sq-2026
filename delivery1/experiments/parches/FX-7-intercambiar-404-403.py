# FX-7: intercambiar 404 y 403
REEMPLAZOS = [
    ('            throw (auth.orgs().canQuery()) ?\n                    ErrorResponse.error("Organization not found.", Response.Status.NOT_FOUND) :\n                    new ForbiddenException();',
     '            throw (auth.orgs().canQuery()) ?\n                    new ForbiddenException() :\n                    ErrorResponse.error("Organization not found.", Response.Status.NOT_FOUND);'),
]
