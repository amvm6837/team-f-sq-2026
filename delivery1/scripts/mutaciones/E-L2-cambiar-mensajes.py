# REQ-03: cambiar los mensajes de error del validador.
# Esperado: fallan todos los casos que verifican el mensaje ('Email not set' y el de dominio).
REEMPLAZOS = [
    ('"Email not set"', '"Email is not set"'),
    ('"Email domain does not match any domain from the organization"',
     '"Email domain does not match the organization"'),
]
