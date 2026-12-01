# REQ-05: quitar el try/catch de save() en DetailOrganization.tsx.
# Esperado: falla EX-6.2 (addError ya no se llama; el rechazo queda sin manejar).
REEMPLAZOS = [
    ("""    try {
      const organization = convertToOrg(org);
      await adminClient.organizations.updateById({ id }, organization);
      addAlert(t("organizationSaveSuccess"));
    } catch (error) {
      addError("organizationSaveError", error);
    }
""",
     """    const organization = convertToOrg(org);
    await adminClient.organizations.updateById({ id }, organization);
    addAlert(t("organizationSaveSuccess"));
"""),
]
