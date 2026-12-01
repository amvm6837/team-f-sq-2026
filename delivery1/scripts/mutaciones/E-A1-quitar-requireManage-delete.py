# REQ-04: quitar la verificación de permiso de delete() en OrganizationResource.
# El texto incluye la línea de la firma para que la coincidencia sea única (update() tiene la misma llamada).
# Esperado: falla DT-4.2 (403).
REEMPLAZOS = [
    ("    public Response delete() {\r\n        auth.orgs().requireManage(organization);\r\n",
     "    public Response delete() {\r\n"),
]
