# REQ-05: pasar un id fijo a findOne en lugar del id de la ruta.
# Esperado: falla EP-6.1 (findOne debe recibir { id: <id de la ruta> }).
REEMPLAZOS = [
    ("      adminClient.organizations.findOne({ id }) as Promise<",
     '      adminClient.organizations.findOne({ id: "fixed-id" }) as Promise<'),
]
