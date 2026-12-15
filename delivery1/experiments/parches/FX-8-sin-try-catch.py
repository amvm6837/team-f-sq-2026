# FX-8: save() sin try/catch
REEMPLAZOS = [
    ('    try {\n      const organization = convertToOrg(org);\n      await adminClient.organizations.updateById({ id }, organization);\n      addAlert(t("organizationSaveSuccess"));\n    } catch (error) {\n      addError("organizationSaveError", error);\n    }\n',
     '    const organization = convertToOrg(org);\n    await adminClient.organizations.updateById({ id }, organization);\n    addAlert(t("organizationSaveSuccess"));\n'),
]
