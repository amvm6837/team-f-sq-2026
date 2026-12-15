# El botón save se habilita aunque no haya cambios. Esperado: ST-6.2.
REEMPLAZOS = [("""                    formState={form.formState}
""", """                    formState={form.formState}
                    allowNonDirty
""")]
