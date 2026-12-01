# REQ-05/07: la cabecera deja de guardar (habilitar/deshabilitar no persiste).
# Esperado: falla ST-6.3.
REEMPLAZOS = [
    ("        <DetailOrganizationHeader save={() => save(form.getValues())} />",
     "        <DetailOrganizationHeader save={() => {}} />"),
]
