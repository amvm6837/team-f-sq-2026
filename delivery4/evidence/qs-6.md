# QS-6 · Modificabilidad — evidencia

Escenario, umbral y variación: [`REQ-03-juan.md`](../requirements/REQ-03-juan.md), HU-6. Responsable: Juan. Fecha: 2026-12-12.

**En una frase.** Agregar una *regla* a un campo de Organizations cuesta un archivo; agregar un *campo* cuesta nueve archivos en cinco módulos y rompe una prueba existente. Si el dato se guarda como atributo de la organización, cuesta cero.

## Cómo se ejecuta
```bash
bash experiments/qs-6/construir.sh ensayo-1        # aplica el parche a una copia y crea team-f/keycloak:qs-6-ensayo-1
KC_IMAGE=team-f/keycloak:qs-6-ensayo-1 docker compose up -d --wait
docker compose run --rm k6 run qs-6/limites-nombre.js                                           # ensayo 1
docker compose run --rm -e CAMPO=contactEmail k6 run qs-6/campo-nuevo.js                        # ensayo 2, con su imagen
docker compose run --rm -e CAMPO=telefonoContacto -e COMO=atributo k6 run qs-6/campo-nuevo.js   # táctica, imagen base
```

## Resultados
| Medida | Umbral | Ensayo 1: regla en `name` | Ensayo 2 (QS-6b): campo `contactEmail` | Táctica: `telefonoContacto` como atributo |
|---|---|---|---|---|
| Archivos de producción | ≤ 2 | 1 | **9** | 0 |
| Módulos Maven | 1 | 1 | **5** | 0 |
| Pruebas existentes por modificar | 0 | 0 | **1** | 0 |
| Casos correctos | 4 de 4 | 4 de 4 | 4 de 4, en una BD nueva | 4 de 4 |
| Líneas agregadas (informativo) | — | 6 | 66 | 0 |
| Suite de D3 | 56 PASS, FAIL T24 | Igual | Igual, en una BD nueva | No se repitió: el sistema es el mismo |
| **Veredicto** | | **PASS** | **FAIL** | **PASS** |

| Corrida | Carpeta |
|---|---|
| Ensayo 1 | `results/qs-6/20261212-122227-ensayo-1/`, `results/regresion/20261212-122232/` |
| Ensayo 2, BD existente | `results/qs-6/20261212-122537-ensayo-2-bd-existente/` |
| Ensayo 2, BD nueva | `results/qs-6/20261212-122826-ensayo-2-bd-nueva/`, `results/regresion/20261212-122832/` |
| Táctica | `results/qs-6/20261212-123049-tactica/` |

Archivos, módulos y líneas se cuentan sobre `experiments/qs-6/ensayo-N/cambio.patch`. La prueba afectada es `server-spi-private/.../KeycloakModelUtilsTest.java`: implementa `OrganizationModel` y deja de compilar al agregarle métodos (se compiló para comprobarlo; la salida no se guardó).

**Punto de partida.** Sin el cambio, crear o editar con 256 caracteres da 500 (`D3:H-2`). Aquí se vio que también ocurre al **editar**. Se comprobó antes del ensayo 1, sin guardar la salida.

## Diagnóstico
- **Por qué pasa el ensayo 1.** Crear y editar terminan en el mismo método, `OrganizationAdapter.setName`. Nuestro indicio previo ("puede tocar más de un módulo") era **incorrecto**.
- **Por qué falla el ensayo 2.** La organización está escrita campo por campo en cada capa: representación de la API, interfaz del modelo, dos conversores, entidad, adaptador JPA, esquema de BD y dos clases de la caché. Ninguna deriva de otra, así que un dato nuevo las recorre todas.
- **Hallazgo al desplegarlo.** Sobre una BD existente, la columna no se creó: el servidor arrancó sano y después respondió 500 (`causa.txt`), y las 57 pruebas de D3 fallaron. Keycloak solo busca migraciones si cambia su número de versión (`QuarkusJpaConnectionProviderFactory.java:280`), y nuestra imagen derivada conserva `999.0.0-SNAPSHOT`. Afecta a compilaciones propias con la misma versión; no demuestra un defecto al actualizar entre versiones publicadas.

## Táctica
**Diferir el enlace** (Bass et al., modificabilidad): el dato se define en ejecución, como atributo de la organización, y no al compilar. Keycloak **ya trae** este mecanismo: la táctica es una decisión de diseño del equipo, no código nuevo.

Reemplaza a la candidata de HU-6 (un único punto de validación), que no atacaba la causa: ese punto ya existe.

**Costo**
- El dato no tiene tipo ni reglas propias: un correo mal escrito se acepta. El único límite es el general de 255 caracteres por valor (`GroupAdapter.java:260`).
- El nombre del atributo es un texto: un error al escribirlo no lo detecta el compilador.
- Si un *mapper* incluye los atributos en el *token*, los incluye **todos**: un dato interno guardado así puede llegar a las aplicaciones (relacionado con QS-5).

**Cuándo no sirve.** Si el dato necesita validación propia, unicidad o lógica del servidor, hay que pagar los nueve archivos.

## Limitaciones
- Los cambios se hicieron con asistencia de IA y la misma persona hizo todos: el tiempo no es comparable con el de un desarrollador y no decide el veredicto.
- Un ensayo por cambio. La huella es contable, no estadística.
- No se corrió la suite de pruebas propia de Keycloak, solo la de D3.
- El ensayo 2 cubre la API. La consola de administración sumaría archivos.
- El umbral (≤ 2 archivos, 1 módulo) es una suposición del equipo.
