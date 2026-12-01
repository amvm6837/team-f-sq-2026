# REQ-05/07: la cabecera deshabilita SIN pedir confirmación.
# Esperado: falla ST-6.4 (al cancelar no debe guardarse nada).
REEMPLAZOS = [
    ("""              if (!value) {
                toggleDisableDialog();
              } else {""",
     """              if (!value) {
                toggleDisableDialog();
                setValue("enabled", false);
                save();
              } else {"""),
]
