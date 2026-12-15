# El botón reset no restablece el formulario. Esperado: ST-6.1.
REEMPLAZOS = [("                    onClick={() => form.reset()}", "                    onClick={() => {}}")]
