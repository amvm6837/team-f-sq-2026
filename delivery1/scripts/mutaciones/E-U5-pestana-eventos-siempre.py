# La pestaña de eventos se muestra siempre (se ignora la condición). Esperado: DT-6.2, DT-6.3, DT-6.4.
REEMPLAZOS = [("""          {realmRepresentation.adminEventsEnabled &&
            hasAccess("view-events") && (""", """          {true && (""")]
