# FX-14: tres cambios en OrganizationResource
REEMPLAZOS = [
    ('        if (removed) {',
     '        if (true) {'),
    ('        } catch (ModelValidationException | OrganizationValidationException ex) {',
     '        } catch (OrganizationValidationException ex) {'),
    ('    public Response update(OrganizationRepresentation organizationRep) {\n        auth.orgs().requireManage(organization);\n',
     '    public Response update(OrganizationRepresentation organizationRep) {\n        auth.orgs().requireManage(organization);\n        if (organizationRep == null) {\n            throw ErrorResponse.error("Organization cannot be null.", Status.BAD_REQUEST);\n        }\n'),
]
