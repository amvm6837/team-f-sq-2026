# FX-13: lista vacía se valida como null
REEMPLAZOS = [
    ('            for (Object value : values) {',
     '            if (values.isEmpty()) {\n                doValidate(null, inputHint, context, config);\n            }\n            for (Object value : values) {'),
]
