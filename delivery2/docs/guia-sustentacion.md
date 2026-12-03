# Delivery 2 — Guía rápida y sustentación (Equipo F)

Cifras de la corrida de referencia `results/20261201-193625/` (resumen: `results/runner-final-REQ12.txt`).
Para profundizar: `evidence/`.

---

## 1. Qué hicimos

**En una frase:** probamos si Keycloak se entiende bien con los componentes que lo rodean, en la funcionalidad **Organizations**, usando componentes reales en contenedores que cada suite crea y destruye.

**Nivel: integración.** No probamos clases sueltas (unitario) ni el sistema solo desde afuera (sistema).
Probamos la **conversación entre componentes**, y verificamos **al otro lado**: si Keycloak dice "201, creada", vamos a PostgreSQL a ver si la fila está.

| Suite | Qué se conecta | Cómo lo comprobamos | Tests | Resultado |
|---|---|---|---|---|
| **S1** | Keycloak ↔ PostgreSQL (K1) | Consulta SQL propia | D1–D15 | 10 PASS, 6 FAIL |
| **S2** | Cliente JS de la Admin UI ↔ API de Keycloak (K2) | Un contrato, verificado en ambos lados | C#, A#, C-T | Proveedor: 16 PASS. Consumidor: 16 PASS, 1 FAIL |
| **S3** | Keycloak ↔ correo SMTP (K3) | Buzón de Mailpit + SQL | M1–M8 | 9 PASS, 1 FAIL |
| **S4** | Keycloak ↔ proveedor de identidad OIDC (K4) | Navegador + SQL + log del IdP | I1–I7 | 5 PASS, 2 FAIL |
| **Flujos** | Todo junto (3 o más componentes) | Navegador + buzón + SQL + API | B1–B5 | 3 PASS, 2 FAIL |
| **Total** | | | **47 casos → 71 veredictos** | **59 PASS, 12 FAIL, 0 ERROR** |

Hay más veredictos que casos porque el contrato se verifica en los dos lados y algunos casos tienen variantes.

**Qué tipos de prueba hay:** conectividad, datos y valores límite, errores, concurrencia, contrato, fallas inyectadas (no responde, rechaza, conexión cortada) y flujos de negocio.

**Qué es real y qué es sustituto:** Keycloak y PostgreSQL son reales. El SMTP corporativo se sustituye por Mailpit y el IdP corporativo por un segundo Keycloak. Toxiproxy daña la red a propósito.

### Los 12 FAIL no son tests dañados: son 9 hallazgos

| # | Qué pasa | Test |
|---|---|---|
| H-1 | Un texto más largo que la columna da **500** en vez de 400 | D4, D7, D8, D9 |
| H-2 | Con 10 altas simultáneas del mismo nombre queda 1 fila (bien), pero varias respuestas son **500** en vez de 409 | D12 |
| H-3 | Si la BD no responde, la petición **sigue sin respuesta a los 35 s** (esperábamos error en ≤ 30 s) | D13 |
| H-4 | Con una URL de 2048 caracteres, el **correo sale pero la invitación no se guarda** | M8 |
| H-5 | La misma URL admite 2048 caracteres en una tabla y 255 en otra | M8 |
| H-6 | Un usuario de otro dominio **no puede entrar** por el IdP; la documentación dice que entra, pero sin membresía | I3 |
| H-7 | Un **invitado** de otro dominio también es rechazado; la documentación dice que la invitación prevalece | I7 |
| H-8 | El cliente JS, creado como en la Admin UI, **no tiene timeout** | C-T |
| H-9 | Quien se registra por invitación queda `MANAGED`; según la documentación esperábamos `UNMANAGED` | B1, B4 |

**Matiz que hay que saber decir:** en H-1, H-2, H-3, H-4 y H-8 la documentación no define qué debe pasar. El esperado lo fijó **el equipo antes de ejecutar** (cláusulas **[Equipo]** en `evidence/contratos-REQ-03.md`). H-6, H-7 y H-9 contradicen la documentación, y en H-9 el código parece intencional.

### ¿Cómo sabemos que los tests sirven? (adecuación)

- **Cobertura de interacción** (no de código): 4 de los 5 conectores y 14 de las 22 operaciones del cliente para organizaciones.
- **Defectos inyectados:** 6. Uno (X5, el *back-channel* del IdP por la dirección equivocada) no lo detectaban los tests de conectividad ni de interfaz, solo I6 de forma indirecta. Reforzamos **I2** y ahora lo detecta.
- **Sin cubrir:** K5 (varias réplicas de Keycloak), reenvío de invitaciones, invitación vencida y aceptación completa por un usuario existente.

---

## 2. Script con ejemplos

[`demo-pruebas.ps1`](demo-pruebas.ps1) corre unos pocos tests **reales** y muestra el veredicto y lo que vio el oráculo.
Necesita Docker Desktop encendido y el entorno preparado (`README.md`, "Primera vez" y "Suites").

```powershell
cd delivery2
pwsh ./docs/demo-pruebas.ps1 limites
```

| Ejemplo | Qué corre | Qué debe salir | Duración aprox. |
|---|---|---|---|
| `limites` | D3 y D4: nombre de 255 y de 256 caracteres | D3 PASS (201). D4 **FAIL** (500 en vez de 400, H-1) | 1 min |
| `romper` | D3 con la columna reducida a 200 (E1.2) | D3 **FAIL**: el test sí detecta el defecto | 2 min |
| `correo` | M1 y M6: invitación normal y tres fallas de SMTP | PASS. Con falla: 500 y 0 invitaciones. Reintento: 204 y 1 correo | 1 min |
| `contrato` | Cliente JS contra el contrato, sin Keycloak | Todo PASS menos **C-T** (sin timeout, H-8) | 20 s |
| `flujo` | B2: login por el IdP y cambio a un email de otro dominio | PASS: rechazo visible, 0 usuarios, 0 membresías | 1 min |
| `todo` | Los cinco | | 5 min |

Termina con exit 0 si los veredictos son **los esperados** (D4 y C-T deben fallar). Probado con `todo` el 2026-12-02: exit 0, evidencia en `results/demo/`.

**Así se ve un test** (D3, en `it/src/test/java/team/f/it/s1/S1KeycloakPostgresTest.java`, sin la línea de registro):

```java
@Test
@DisplayName("D3 límite: nombre de 255 caracteres cruza K2→K1 y se almacena íntegro")
void d3() {
    String name = "a".repeat(255);
    Resp r = createOrg(KcAdmin.obj().put("name", name).put("alias", "d3"));   // se le pide a Keycloak
    assertEquals(201, r.status(), "K1-04: " + r);
    assertEquals(name, db.str("SELECT name FROM org WHERE realm_id = ? AND alias = 'd3'", realm),
            "K1-04: almacenado íntegro");                                     // se comprueba en PostgreSQL
}
```

**Las suites completas** (unos 10 min, 71 veredictos): `pwsh ./run-tests.ps1`, o una sola con `-Suite s1`.
Este comando termina con **exit 1**, y es correcto: los hallazgos siguen siendo FAIL.

---

## 3. Sustentación (máximo 5 minutos)

**Antes de empezar:** encender Docker y correr `limites` con anticipación. Dejar abiertos esa salida, el diagrama `evidence/diagramas/componentes-conectores.png` y `results/runner-final-REQ12.txt`.
**No correr la demo en vivo**: tarda 1 min o más; mostrar la salida ya lista.

| Tiempo | Mostrar | Qué decir |
|---|---|---|
| **0:00–0:40** Qué y por qué | Diagrama | "Probamos Keycloak, en su funcionalidad Organizations. En esta entrega no miramos las piezas por separado, sino si se entienden entre sí. Identificamos cinco conectores y elegimos cuatro por riesgo: base de datos, API con el cliente JavaScript, correo y proveedor de identidad. El quinto, entre réplicas de Keycloak, queda como riesgo residual." |
| **0:40–1:30** Cómo | Diagrama | "Primero escribimos el contrato de cada conector, de ahí derivamos 47 casos y solo después programamos. Integramos de abajo hacia arriba: base de datos, correo, identidad, cliente y, al final, flujos completos. Testcontainers crea el entorno con puertos aleatorios y cada test usa su propio realm. La regla clave es comprobar al otro lado: no le creemos a la respuesta de Keycloak, miramos la base de datos o el buzón." |
| **1:30–2:30** Ejemplo | Salida de `limites` | "Con un nombre de 255 caracteres, Keycloak responde 201 y la fila queda íntegra. Con 256 esperábamos un 400, pero responde 500: el límite solo existe en la base de datos. No quedan datos a medias, pero el error es incorrecto. Es un defecto que solo aparece cuando los dos componentes trabajan juntos." |
| **2:30–3:40** Resultados | Resumen del runner | "Son 71 veredictos: 59 pasan y 12 fallan. Esos 12 corresponden a 9 hallazgos y no los maquillamos: el test conserva lo que dice el contrato. Destaco tres. Uno: puede salir un correo de invitación sin que la invitación quede guardada. Dos: si la base de datos no responde, la petición sigue colgada a los 35 segundos. Tres: un invitado de otro dominio es rechazado, aunque la documentación dice que la invitación prevalece." |
| **3:40–4:30** ¿Sirven los tests? | Tabla de §3 de `evidence/adecuacion-REQ-12.md` | "Metimos seis defectos a propósito. Uno, la dirección equivocada hacia el proveedor de identidad, solo se detectaba de forma indirecta. Reforzamos el test I2 para que mire por dónde cruzó el mensaje, y ahora falla cuando debe. En cobertura, ejercitamos 14 de las 22 operaciones del cliente." |
| **4:30–5:00** Cierre | — | "No cubrimos varias réplicas, invitaciones vencidas ni correo con TLS. La lección: dos componentes pueden funcionar bien por separado y fallar en la unión, y eso solo se ve mirando los dos lados." |

**Si se alarga el tiempo:** recortar la cobertura (3:40) y dejar dos hallazgos en lugar de tres. No recortar el ejemplo.

### Preguntas probables

| Pregunta | Respuesta corta |
|---|---|
| ¿Por qué entregan con tests en rojo? | Porque muestran defectos reales. Cambiar el esperado para ponerlos en verde sería ocultarlos. Hay 0 ERROR: ningún fallo es del arnés. |
| ¿Quién dice que debe ser 400 y no 500? | La API solo declara 400 para datos inválidos, pero el caso del límite no está documentado. Lo fijamos nosotros **antes** de ejecutar y está marcado **[Equipo]**. |
| ¿Por qué B1 no es una prueba de sistema? | Porque verifica cada conector: 1 correo en el buzón, la invitación borrada y la membresía en la BD. Además, el SMTP es un sustituto. |
| ¿Mailpit no es un mock? | Es un servidor SMTP real que sustituye a una parte **externa**, lo que permite el PDF. No hay mocks de Keycloak ni de PostgreSQL. |
| ¿Y en el contrato, el consumidor no usa un *stub*? | Sí: cada lado se verifica por separado contra el mismo archivo. El cliente JS es el código real y el lado proveedor usa el Keycloak real. |
| ¿Cómo aíslan los datos? | Un realm nuevo por test, que se borra al final, y el buzón vaciado. No sirve `ROLLBACK`, porque Keycloak y nuestro oráculo usan conexiones distintas. |
| ¿Cómo saben que un test puede fallar? | Rompemos cosas a propósito (E#.#). Ejemplo: con la columna en 200, D3 se pone en rojo. Límite: D6, M5 y B3 solo se vieron fallar por su oráculo, y en S2 no hay un experimento por interacción. |
| ¿Por qué no Pact? | No está en el repositorio. Hicimos el contrato a mano, como en el laboratorio: un JSON que leen los dos lados. |
