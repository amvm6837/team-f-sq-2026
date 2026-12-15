# REQ-03: invertir el resultado de la comparación de dominio en validateEmailDomainMatch.
# Esperado: fallan DT-3.6, DT-3.7, DT-3.10, DT-3.11 (y otros casos que dependan de la comparación).
REEMPLAZOS = [
    ("            if (expectedDomain.equals(domain)) {",
     "            if (!expectedDomain.equals(domain)) {"),
]
