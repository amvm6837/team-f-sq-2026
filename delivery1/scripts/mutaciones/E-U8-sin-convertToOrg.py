# Se envían los valores del formulario sin convertir. Esperado: EP-6.2.
REEMPLAZOS = [("      await adminClient.organizations.updateById({ id }, organization);",
               "      await adminClient.organizations.updateById({ id }, org);")]
