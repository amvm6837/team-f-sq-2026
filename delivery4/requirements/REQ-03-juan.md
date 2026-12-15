# REQ-03 — Juan · Deployabilidad, integrabilidad y modificabilidad

Los tres son de **diseño**: la prueba es hacer el cambio de verdad y medir su costo. La segunda verificación usa **otro cambio de la misma clase**.

Archivos propios, con N = 4, 5 y 6: `quality/qs-N/`, `experiments/qs-N/`, `results/qs-N/`, `evidence/qs-N.md` y `deploy/overlays/qs-N-*.yml`.

Orden sugerido: HU-6 (no necesita la base), HU-4 (Jeyson puede necesitar su overlay de réplicas) y HU-5.

---

## HU-4 · Deployabilidad (QS-4)
**Como** operador de la plataforma, **quiero** desplegar un cambio de configuración en horario laboral, **para** no tener que esperar una ventana nocturna ni sacar a nadie del sistema.

**Riesgo.** Si Keycloak se cae al desplegar, nadie puede entrar a ninguna aplicación.

| Elemento | QS-4 |
|---|---|
| **Fuente** | Un operador del equipo |
| **Estímulo** | Desplegar un cambio de configuración que exige reiniciar Keycloak: activar métricas (`--metrics-enabled=true`) |
| **Artefacto** | El despliegue de Keycloak (Compose y configuración) |
| **Entorno** | Sistema en operación, con un cliente que inicia sesión cada 500 ms desde 10 s antes del cambio |
| **Respuesta** | El cambio queda activo y el servicio sigue respondiendo durante el despliegue |
| **Medida de la respuesta** | **0 logins fallidos** durante el despliegue, **1 comando** y **≤ 5 min** hasta que el cambio esté activo. Fuente del 0: Keycloak define la actualización progresiva como "zero downtime" (`update-compatibility.adoc:26`). **[Suposición]** para 1 comando y 5 min |

**Hipótesis (no es un resultado).** FAIL: hay una sola instancia, y recrearla deja el servicio caído mientras arranca.

**Diseño de la prueba**
- Modelo de cambio: configuración del despliegue. Enfoque: basado en cambios, con un cliente que observa.
- Se registra: logins fallidos, ventana sin servicio, duración, pasos y archivos tocados. 3 repeticiones.
- Aquí la indisponibilidad **es** lo que se mide: cuenta como FAIL. Antes del cambio, el cliente debe llevar 10 s sin fallos; si no, INCONCLUSO.

**Táctica candidata.** Dos instancias que se reemplazan de a una. Categoría: gestionar el pipeline de despliegue (despliegue gradual, comandos en un script); patrón: *rolling upgrade*. Costo esperado: el doble de memoria, más conexiones a la BD y caché en clúster.
- Antes, comprobar el cambio con `kc.sh update-compatibility check`: no todos admiten actualización progresiva.
- PostgreSQL usa su límite de conexiones por defecto. Con dos instancias, revisar que alcance para la suma de sus *pools*.
- Las sesiones deben sobrevivir: un *token* emitido por una instancia se renueva en la otra.
- **Segundo cambio, misma clase**: otra opción que exija reinicio y que el chequeo acepte.

**Tareas**
- [x] Aprobar o ajustar el umbral antes de correr. *(12-dic)*
- [x] Cliente observador y script de despliegue en `quality/qs-4/`. *(12-dic)*
- [x] Veredicto (**FAIL**), diagnóstico, overlay `qs-4-replicas.yml` y segunda verificación (**PASS**). *(12-dic)*
- [x] Avisar a Jeyson cuando el overlay esté listo. *(No lo usó: eligió 4 vCPU para QS-2.)*
- [x] [`evidence/qs-4.md`](../evidence/qs-4.md). *(12-dic)*

---

## HU-5 · Integrabilidad (QS-5)
**Como** equipo de una aplicación nueva, **quiero** conectarme a Keycloak y recibir la organización del usuario, **para** autorizar por organización sin pedir cambios en el servidor de identidad.

**Riesgo.** Cada cliente nuevo repite esta integración. En D3 los *claims* de organización quedaron fuera, como riesgo residual (documento de D3, §3.1).

| Elemento | QS-5 |
|---|---|
| **Fuente** | El equipo de una aplicación nueva, "Portal B2B" |
| **Estímulo** | Integrar la aplicación por OIDC. Su contrato exige, en el *ID token*, el alias, el id y el atributo `plan` de la organización |
| **Artefacto** | La interfaz de integración de Keycloak: clientes, *scopes* y *mappers* del realm `team-f` |
| **Entorno** | Tiempo de integración, con el sistema en operación y otro cliente ya integrado (`sq-login`) |
| **Respuesta** | La aplicación autentica a un miembro y recibe los tres datos; los clientes existentes siguen igual |
| **Medida de la respuesta** | **3 de 3 datos** del contrato recibidos, **0 archivos de Keycloak modificados**, **0 reinicios**, **≤ 3 objetos de configuración** creados o modificados y **0 cambios** en el *token* de `sq-login`. Fuente: **[Suposición]** del equipo. Apoyo: el id y los atributos se activan por configuración en el *mapper* (`mapping-organization-claims.adoc:28`) |

**Hipótesis (no es un resultado).** Abierta. El *mapper* vive en un *scope* que comparten todos los clientes: editarlo sirve a la aplicación nueva, pero puede cambiar lo que reciben los demás cuando piden `organization`.

**Diseño de la prueba**
- Modelo de cambio: integración de un elemento nuevo. Enfoque: basado en cambios.
- Guardar el *token* de `sq-login` (pidiendo `openid organization`) antes y después, y comparar los *claims*, sin los que cambian siempre (fechas, identificadores de sesión). Contar objetos por diferencia entre dos exportaciones del realm.
- Medir además tiempo y pasos.
- **Variación si pasa** (cambia el estímulo): la aplicación es heredada y exige un *claim* plano `org_id`, no el objeto anidado que documenta Keycloak.

**Tácticas candidatas.** *Scope* propio para la aplicación (limitar dependencias: encapsular), o un *mapper* que adapte el formato (adaptar: ajustar la interfaz). Costo esperado: un objeto más que mantener por aplicación.
- **Segundo cambio, misma clase**: integrar otra aplicación con un contrato distinto.

**Tareas**
- [x] Aprobar o ajustar el umbral antes de integrar. *(12-dic)*
- [x] Contrato de la aplicación escrito antes de integrar, en `quality/qs-5/`. *(12-dic)*
- [x] Ensayo, tabla de medidas y veredicto: **FAIL**. *(12-dic)*
- [x] Táctica y segunda verificación con `facturacion`: **PASS**. *(12-dic)*
- [x] [`evidence/qs-5.md`](../evidence/qs-5.md). *(12-dic)*

---

## HU-6 · Modificabilidad (QS-6)
**Como** desarrollador del equipo, **quiero** agregar una regla de longitud a un campo de Organizations tocando un solo lugar, **para** corregir defectos de validación sin olvidar un punto de entrada.

**Riesgo.** Es un defecto real y abierto: un nombre de 256 caracteres da un error 500 genérico (`D3:H-2`, `D2:H-1`). Solo la base de datos impone el límite.

| Elemento | QS-6 |
|---|---|
| **Fuente** | Un desarrollador del equipo, que conoce el módulo Organizations |
| **Estímulo** | Un cambio correctivo: rechazar con un mensaje claro los nombres de organización de más de 255 caracteres |
| **Artefacto** | El código de Keycloak que valida organizaciones, y sus pruebas |
| **Entorno** | Tiempo de desarrollo, sobre una copia del código en `d22c7c58` |
| **Respuesta** | El cambio se implementa, se prueba y se despliega; crear **y** editar con 256 caracteres responden 400 con mensaje, y con 255 se aceptan |
| **Medida de la respuesta** | **≤ 2 archivos de producción en 1 módulo Maven**, **0 pruebas existentes modificadas** y los **4 casos** (crear y editar, con 255 y 256) correctos. Fuente: **[Suposición]** del equipo |

**Indicios del código (no son un resultado).** La validación está repartida: el alias se valida en `JpaOrganizationProvider.java:116`; la URL, en tres sitios (`OrganizationsResource.java:112`, `OrganizationResource.java:129` y `DefaultExportImportManager.java:1807`); los dominios, en `Organizations.java:333`. Cubrir crear y editar puede tocar más de un módulo.

**Diseño de la prueba**
- Modelo de cambio: correctivo, clase "límite de longitud de un campo". Enfoque: basado en cambios (ensayo de modificación).
- El cambio va como parche en `experiments/qs-6/`, compilado en una imagen derivada (patrón de `../../delivery3/experiments/e1.2/`). La carpeta `keycloak/` no se toca.
- Tabla de medidas: módulos, archivos (código / pruebas), líneas, pruebas cambiadas, pasos de despliegue y tiempo.
- Comprobación: los 4 casos por la API y la suite de D3.

**Variación QS-6b** *(fijada el 12-dic, después de que el ensayo 1 pasara y antes de ejecutarla)*. Cambia solo el **estímulo**: un cambio perfectivo, agregar a la organización un dato nuevo y opcional, `contactEmail`, de hasta 255 caracteres. Hereda los otros cinco elementos y el umbral: ≤ 2 archivos de producción en 1 módulo, 0 pruebas existentes modificadas y 4 casos correctos (crear con el dato, editarlo, leerlo y rechazar 256 caracteres con un 400). Se implementa solo para la API; la consola sumaría más archivos.

**Táctica candidata.** Un solo punto de validación de la organización, que usen crear, editar e importar. Categoría: aumentar la cohesión y reducir el acoplamiento (encapsular). Costo esperado: un refactor que toca más archivos una vez; además, el límite queda escrito en el código y en la BD.
- **Segundo cambio, misma clase**: `description` de más de 4.000 caracteres (`D2:H-1`). El veredicto usa **solo** el segundo cambio; el costo del refactor se reporta aparte.

**Tareas**
- [x] Aprobar o ajustar el umbral antes de empezar el cambio. *(12-dic)*
- [x] Ensayo 1, tabla de medidas y veredicto: **PASS**. *(12-dic)*
- [x] Variación QS-6b: **FAIL**. Diagnóstico, táctica y segunda verificación con otro campo: **PASS**. *(12-dic)*
- [x] [`evidence/qs-6.md`](../evidence/qs-6.md). *(12-dic)*

**Limitación que hay que declarar.** La misma persona hace ambos cambios y aprende en el primero: el tiempo se reporta, pero no decide el veredicto.

## Bitácora

**2026-12-12 · QS-6.**
- El ensayo 1 pasó: crear y editar comparten `OrganizationAdapter.setName`. El indicio "puede tocar más de un módulo" era incorrecto.
- Por eso la táctica candidata (un único punto de validación) se descartó: ese punto ya existe. En su lugar se usó **diferir el enlace**, con los atributos de la organización. El segundo cambio fue `telefonoContacto`, de la misma clase que `contactEmail`, y no `description`.
- Al ensayar QS-6b sobre una BD existente, la columna nueva no se creó y el servidor respondió 500. Detalle en la evidencia.

**2026-12-12 · QS-4.**
- La primera versión de la táctica falló 1 de 3 repeticiones: HAProxy enviaba logins a instancias recién creadas antes de chequearlas. Corregido con `init-state down` y repetidas las seis corridas.
- Para correr algo sobre las réplicas sin volver a una instancia: `export COMPOSE_PATH_SEPARATOR=';' COMPOSE_FILE='docker-compose.yml;deploy/overlays/qs-4-replicas.yml'`.

**2026-12-12 · QS-5.**
- La hipótesis se confirmó: editar el *mapper* compartido cambia el *token* de `sq-login`.
- El *mapper* propio no sirve si la aplicación exige el *claim* `organization`; ahí hace falta un *scope* propio.
- El conteo de objetos tenía un error (orden de listas). Corregido y repetidos los cuatro ensayos.
