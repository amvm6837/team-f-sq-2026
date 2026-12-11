# Presentación — Entrega 3 · Equipo F

Fuente: `evidence/team-F-p3-es.md` y el enunciado *Project Delivery 3*. Formato: el de la presentación de la Entrega 2 (`docs/[REFERENCIA] Entrega-2-Team-F.pptx`), 16:9.

Cada slide tiene:
- `ETIQUETA` en mayúsculas;
- un **titular**;
- tarjetas (título · `TAG` · contenido);
- un **recuadro** inferior con la idea que hay que llevarse.

Las notas del presentador van en `<!-- Notas: … -->` y no se muestran.

**Duración objetivo: menos de 6 min.** Son 6 slides de ≈ 55 s cada una, más la portada.

---

<!-- slide: portada (fondo oscuro, como la Entrega 2) -->

# Entrega 3: Verificación funcional a nivel de sistema

Organizations de Keycloak, desplegado y probado como caja negra

`INTEGRANTES GRUPO F`
Juan David Carranza, Diana Fernanda Reyes, Andrés Mauricio Velandia, Jeyson Steven Amado, Luis Hernán Gómez, Sergio Arévalo

<!-- Notas (10 s): Pasar directo a la slide 1. -->

---

`1 · QUÉ SE PROBÓ`

## Seis funcionalidades de Organizations, elegidas por riesgo

| | Funcionalidad | Por qué |
|---|---|---|
| F1 | Crear una organización | Muchas reglas de entrada; en la Entrega 2 un nombre largo dio **error 500** |
| F2 | Gestionar dominios | El dominio decide a qué organización pertenece un correo |
| F3 | Gestionar miembros | Quitar a un miembro gestionado **borra su cuenta** |
| F4 | Invitar por correo | **Riesgo más alto**: cruza API, correo y navegador; tuvo 2 defectos en la Entrega 2 |
| F5 | Habilitar / deshabilitar | Control de acceso: decide quién puede entrar |
| F6 | Eliminar una organización | Borrado **irreversible** de cuentas |

**14 requisitos (FR-01 … FR-14)**, cada uno citado a la documentación oficial. Lo que la documentación no dice se marcó como **[Suposición]** antes de ejecutar (7 de 14 tienen alguna).

> **Fuera, por menor riesgo:** IdP externo (ya probado en la Entrega 2), grupos y atributos (bajo impacto), *claims* (afectan a las aplicaciones cliente).

<!-- Notas (55 s): El criterio es impacto si falla: bloquear o borrar cuentas, o algo que ya falló antes. El enunciado pide al menos 5; elegimos 6. Ejemplo de suposición: "el nombre es único" está documentado; "un nombre repetido se rechaza con un mensaje y no se crea nada" no lo está, y lo fijamos nosotros antes de correr. -->

---

`2 · DISEÑO Y RESULTADOS`

## 57 casos, cuatro técnicas: 56 PASS · 1 FAIL

**Partición de equivalencia** · `ALIAS, DOMINIOS, CORREOS`
Alias: 4 clases inválidas (espacio, `\`, carácter de control, `*` solo) y 3 válidas.

**Valores límite** · `DOMINIOS`
"Máximo 10 partes": 10 → se acepta; **11 → se rechaza**.

**Transición de estados** · `MEMBRESÍA`
Sin membresía → no gestionado ↔ gestionado → quitado; más 3 transiciones inválidas.

**Tabla de decisión** · `ACCESO`
¿Organización habilitada? × ¿miembro gestionado? → ¿puede entrar? Solo "deshabilitada + gestionado" no entra.

**Resultado:** 51 casos por la API + 6 escenarios por la UI. **14/14 requisitos con casos.** 4 corridas completas, veredictos idénticos.

> **El único FAIL es un defecto real (H-1):** un dominio de 11 partes **se acepta** (201), aunque la documentación dice "no más de 10". Lo encontró el caso de valor límite. El test se queda en rojo: el esperado sale del requisito.

<!-- Notas (55 s): Si sobra un segundo: la sesión exploratoria encontró un segundo defecto (H-2): un nombre de 256 caracteres da error 500 sin explicar el límite. Ningún requisito fija esa longitud, por eso ninguna técnica formal lo habría probado. -->

---

`3 · ESCENARIOS ENCADENADOS`

## Dos flujos E2E: por dónde entran y dónde se observan

**Diagrama de componentes** (en el .pptx, dibujado con formas): el navegador tiene dos aplicaciones y el servidor tres interfaces.

```
            Selenium  ┌── CHROMIUM · lo que ve el usuario ──┐ HTTP ┌─ SERVIDOR KEYCLOAK :8080 · entrada ─┐       ┌ ─ ─ ─ ─ ─ ─ ┐
 ┌────────┐ ────────▶ │ Consola de administración (React)   │─────▶│ API REST de administración          │- - - ▶  PostgreSQL
 │ Runner │           │   el admin       A1 A4 · B1 B3 B4   │      │ Login OIDC en 2 pasos               │         interno
 │ pytest │           │ Consola de cuenta (React)           │◀────▶│   ① identidad (Organizations)       │       └ ─ ─ ─ ─ ─ ─ ┘
 │Selenium│           │   la persona     A3 · B2 B3 B4      │ OIDC │   ② contraseña · registro           │ SMTP  ┌─────────────┐
 └────────┘           └─────────────────────────────────────┘      │ Tokens (directo) ← casos por API    │──────▶│ Mailpit  A2 │
   │   ▲                                                           └─────────────────────────────────────┘       │ observación │
   │   └─────────── HTTP: prepara y verifica (API) ──────────────────────────▲                                    └─────────────┘
   └ - - - - - - - - - - - observa: el buzón por destinatario (API de Mailpit) - - - - - - - - - - - - - - - - - - - - ┘
```

| A · Invitación → membresía (U3) | B · Miembro → cuenta eliminada (U4) |
|---|---|
| `A1` consola → API: invitar; ve *Pending* | `B1` consola → API: agregar; runner → API: gestionado |
| `A2` SMTP → Mailpit: llega 1 correo con el enlace | `B2` consola de cuenta → login ① ② → entra |
| `A3` enlace → registro (login) → consola de cuenta | `B3` consola: deshabilitar → login ①: "Account is disabled" |
| `A4` consola: es miembro; la invitación desaparece | `B4` consola: eliminar → API: la cuenta da 404; no entra |

> **B no sale de Keycloak, pero cruza dos aplicaciones y dos interfaces:** el login real en dos pasos, que los casos por API no recorren (piden el *token* directo). Todo se verifica en la frontera, nunca en PostgreSQL. U3 → FR-07, FR-10, FR-12 · U4 → FR-07, FR-13, FR-14.

<!-- Notas (55 s): Recorrer A: consola → API → correo en Mailpit → enlace → registro → consola de cuenta. Luego B: el admin actúa en su consola; la persona entra por SU consola, que la manda al login en dos pasos.
SI PREGUNTAN si B vale la pena siendo todo Keycloak: "B no cruza el correo, pero prueba el login real por el navegador, que con Organizations es en dos pasos y que los casos por API no recorren, porque piden el token directo. Ese escenario mostró que el sistema dice Account is disabled antes de pedir la contraseña (X18). Y cuando desconfiguramos el cliente de la consola de cuenta (E2.1), fallaron U3 y U4 y ninguno de los 51 casos de API. Prueba lo que hace un admin y lo que le pasa a otra persona." Si insiste: las acciones del admin también se podrían hacer por API; el valor de B está en el lado de la persona. -->

---

`4 · IMPLEMENTACIÓN Y EJECUCIÓN`

## pytest para todo, Selenium solo para la UI

**pytest + requests** · `57 TESTS · 51 POR API`
Una prueba de sistema habla con el sistema **desde afuera**: por HTTP y por un navegador. El lenguaje del test no tiene que ser el del sistema (servidor en Java, consolas en JavaScript). Es el mismo stack del laboratorio.

**`conftest.py`** · `INFRAESTRUCTURA COMÚN`
- Clientes de la API REST y del buzón (Mailpit).
- Datos únicos por test.
- **Criterio de entrada:** si el sistema no responde, todo es INCONCLUSO, nunca FAIL.

**Selenium 4.27 + Chromium** · `6 ESCENARIOS DE UI`
Page Object: un módulo con 5 páginas (consola, organizaciones, organización, login, enlace de invitación). Todos los selectores y todas las esperas viven ahí. Las esperas son **por condición** (elemento visible, página anterior descartada, ruta de la URL), nunca por tiempo fijo.

**Trazabilidad** · `@pytest.mark.fr("FR-06")`
Cada test declara sus requisitos; al terminar, el runner genera la matriz requisito → casos → veredictos.

> **Todo corre dentro de un contenedor** del mismo Docker Compose (Python 3.12, Chromium *headless*): solo hace falta Docker Desktop. `bash scripts/run-system-tests.sh` → carpeta fechada con veredictos, matriz y capturas.

<!-- Notas (60 s): ¿Por qué no Java o JS? Porque la prueba es de caja negra: no importa nada del código del sistema, solo habla HTTP y maneja un navegador. Por qué API para la amplitud: 51 casos en ≈ 5 s frente a 6 escenarios de UI en ≈ 27 s. La UI se reserva para lo que solo ella muestra. -->

---

`5 · CONTROL DE LOS DATOS DE PRUEBA`

## Cada corrida parte de cero y ningún test pisa a otro

**Despliegue con un comando** · `DOCKER COMPOSE`
`docker compose up -d --wait` → Keycloak + PostgreSQL + Mailpit, listo en **31 s**. `down -v` borra todo.

**Realm base versionado** · `ESTADO INICIAL CONOCIDO`
Un archivo en el repositorio, importado al arrancar: 0 organizaciones, 0 usuarios, correo hacia Mailpit.

**Datos únicos por test** · `SUFIJO ALEATORIO`
Cada nombre, dominio y correo lleva un sufijo propio: ningún test depende de otro ni del orden.

**Observar solo lo propio** · `FILTROS Y CONTEOS`
Buzón filtrado por destinatario, organizaciones por nombre exacto; conteos antes/después para comprobar que "no se creó nada".

> **Punto de entrada:** Keycloak (UI y API). **Punto de observación:** respuestas, pantallas y el buzón de Mailpit. **Interno:** PostgreSQL, que ningún test lee.

<!-- Notas (55 s): Mailpit reemplaza al servidor de correo corporativo: un correo enviado es una salida del sistema que podemos observar. Un detalle real: Keycloak se declaraba "listo" antes de cargar los datos; la primera corrida dio todo INCONCLUSO y corregimos la señal de "listo". -->

---

`6 · EXPERIMENTOS`

## Romper a propósito: ¿la suite detecta lo que debe?

| Qué se rompió | Qué pasó |
|---|---|
| Keycloak detenido | **57 INCONCLUSO, 0 FAIL**: el criterio de entrada funciona |
| Versión nueva con un defecto de límite | **Solo** el caso de valor límite falla; la UI no lo ve |
| URL pública distinta / cliente mal configurado | **Solo** fallan los escenarios de UI; los 51 casos de API no cambian |
| Esperas quitadas / `sleep(1)` fijo | Sin esperas falla **al azar**; con `sleep`, pasa pero **≈ 50 % más lenta** |
| Vigencia de invitaciones de 12 h → 10 min | **Nada** cambia: ningún requisito la fija |

Cada experimento se aplicó, se corrió la suite y se revirtió; después, la suite volvió a dar los veredictos de referencia.

> **La API y la UI ven defectos distintos:** la API da amplitud y precisión en los límites; la UI, la configuración y el recorrido de la persona. Y lo que ningún requisito dice, ningún test lo vigila.

<!-- Notas (55 s): Cerrar con la última fila: es la lección del curso, la cobertura de requisitos no protege lo que los requisitos no dicen. "Gracias, ¿preguntas?". -->
