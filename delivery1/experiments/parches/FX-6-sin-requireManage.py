# FX-6: delete() sin verificación de permiso
REEMPLAZOS = [
    ('    public Response delete() {\n        auth.orgs().requireManage(organization);\n',
     '    public Response delete() {\n'),
]
