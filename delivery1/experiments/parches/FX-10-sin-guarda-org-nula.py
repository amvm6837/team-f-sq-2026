# FX-10: sin guarda de org nula
REEMPLAZOS = [
    ('        if (organization == null || (user != null',
     '        if ((user != null'),
]
