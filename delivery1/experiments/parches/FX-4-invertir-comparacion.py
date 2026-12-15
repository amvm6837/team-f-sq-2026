# FX-4/FX-9: invertir la comparación de dominio en validateEmailDomainMatch
REEMPLAZOS = [
    ('            if (expectedDomain.equals(domain)) {',
     '            if (!expectedDomain.equals(domain)) {'),
]
