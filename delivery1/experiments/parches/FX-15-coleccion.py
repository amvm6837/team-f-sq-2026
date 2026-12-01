# FX-15: dos cambios en OrganizationsResource
REEMPLAZOS = [
    ('            throw ErrorResponse.error(mde.getMessage(), Status.CONFLICT);',
     '            throw ErrorResponse.error(mde.getMessage(), Status.BAD_REQUEST);'),
    ('        } catch (ModelValidationException | OrganizationValidationException ex) {',
     '        } catch (OrganizationValidationException ex) {'),
]
