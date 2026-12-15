# REQ-03 — Lógica: `OrganizationMemberValidator`

## Objetivo
Verificar en aislamiento las reglas de validación del dominio de correo de los miembros de una organización.

## Ubicación
- Clase: `keycloak/services/src/main/java/org/keycloak/organization/validator/OrganizationMemberValidator.java`
- Test: `keycloak/services/src/test/java/org/keycloak/organization/validator/OrganizationMemberValidatorTest.java`. Va en el **mismo paquete** porque `doValidate` es `protected`. Se mantiene una copia en `delivery1/tests/java/...` para el entregable.
- Se elimina `delivery1/tests/java/org/keycloak/sq/logic/OrganizationMemberValidatorTest.java` (no compila y tiene casos contradictorios).

## Contrato (fuente: el código; todo se marca **[Suposición]** salvo que se encuentre en la documentación de Keycloak sobre Organizations, que hay que buscar y citar)
- Pre: `value` es el valor del atributo; `inputHint` es el nombre del atributo; `context` es un `UserProfileAttributeValidationContext`.
- Se omite (sin error) si: no se resuelve la organización; o hay usuario, el contexto no es `IDP_REVIEW` y el usuario no es miembro; o `inputHint` no es `email`.
- Email en blanco: agrega **un** error con id `organization-member-validator` y mensaje `Email not set`.
- Formato de email inválido: este validador no agrega error propio; delega en el validador de email (que puede agregar el suyo).
- `IDP_REVIEW`: los dominios esperados son los de la org vinculados al IdP del flujo de broker. Si no hay contexto de broker, el IdP no está vinculado o no hay dominios, no hay error. Si el dominio no coincide, agrega un error.
- Usuario gestionado (managed): los dominios esperados son los vinculados a sus IdP "home". Mismas reglas.
- Usuario no gestionado (unmanaged): no hay validación.
- Error de dominio: **un** error con id `organization-member-validator` y mensaje `Email domain does not match any domain from the organization`.
- `isSupported` es true solo si la feature `ORGANIZATION` está habilitada.

Antes de cerrar el contrato, revisar qué pasa con `user == null` (p. ej. registro) y dejarlo explícito.

## Dependencias y dobles
| Dependencia | Doble | Suposición que hace el doble |
|---|---|---|
| `UserProfileAttributeValidationContext` | mock (no `ValidationContext` genérico: el código hace un cast) | `addError` acumula errores; `getSession` y `getAttributeContext` son consistentes |
| `AttributeContext` | stub | devuelve el usuario y el `UserProfileContext` configurados |
| `KeycloakSession` | mock | `getAttribute(BrokeredIdentityContext...)` devuelve el contexto de broker o null |
| `OrganizationModel` | stub | `isMember`, `isManaged`, `getDomains`, `getIdentityProviders` coherentes entre sí |
| `Organizations.resolveOrganization`, `getMatchingDomain`, `resolveHomeBroker` (estáticos) | `mockStatic` con try-with-resources; se cierra en cada test | `getMatchingDomain` devuelve el dominio de la org que corresponde al email |
| Validador de email (`emailValidator()`, estático) | `mockStatic` / stub | devuelve válido o inválido según el caso |
| Feature flags (`Profile`) | stub o configuración de perfil de test | — |

No determinismo: no hay reloj ni aleatoriedad. El orden de ejecución no importa porque cada test crea sus dobles y cierra los mocks estáticos.

## Casos (tabla de decisión principal + EP/BVA + excepcionales)
| ID | Condición | Esperado |
|---|---|---|
| DT-3.1 | Org no resuelta | 0 errores; el validador de email no se invoca |
| DT-3.2 | Usuario no miembro, contexto ≠ IDP_REVIEW | 0 errores |
| DT-3.3 | `inputHint` ≠ `email` | 0 errores |
| EP-3.1/BV-3.1/BV-3.2 | Email `null`, `""`, `"   "` | exactamente 1 error, id y mensaje `Email not set` |
| EX-3.1 | Formato inválido | 0 errores con id `organization-member-validator` |
| DT-3.4 | Miembro unmanaged | 0 errores |
| DT-3.5 | Managed sin IdP home | 0 errores |
| DT-3.6 | Managed, dominio coincide | 0 errores |
| DT-3.7 | Managed, dominio no coincide | exactamente 1 error, id y mensaje de dominio |
| DT-3.8 | IDP_REVIEW sin contexto de broker | 0 errores |
| DT-3.9 | IDP_REVIEW con IdP no vinculado a la org | 0 errores |
| DT-3.10 | IDP_REVIEW, vinculado, coincide | 0 errores |
| DT-3.11 | IDP_REVIEW, vinculado, no coincide | 1 error de dominio |
| EP-3.2 | Feature deshabilitada / habilitada | `isSupported` false / true |

Cada caso debe tener un arranque **distinto** que produzca su condición. Si dos casos tienen el mismo arranque y esperan cosas distintas, el diseño está mal (ese fue el error de la versión anterior).

## Oráculo
Verificar el número exacto de errores, el id del validador y el mensaje (capturando el argumento de `addError`). No basta con "se llamó a `addError`".

## Criterios de aceptación
- [x] Los tests se ejecutan con `java-tests` (solo esta clase) y todos pasan. Los reportes Surefire están copiados en `results/`. Resultado: **24/24** (`results/java-tests-REQ-03-sin-red.log`, `results/surefire/`, `results/java-veredictos.txt`).
- [x] Cada `@DisplayName` empieza con su ID. Surefire está configurado para escribir el `@DisplayName` como nombre del caso; los 24 nombres en `results/surefire/TEST-…OrganizationMemberValidatorTest.xml` empiezan con DT-/EP-/BV-/EX-.
- [x] Al invertir el resultado de la comparación de dominio en el código, fallan DT-3.6/3.7/3.10/3.11. Al cambiar el mensaje de error, fallan los casos de mensaje. Se documenta en REQ-08 y se revierte. E-L1: 6 FAIL (DT-3.6, 3.7, 3.10, 3.11, 3.12, 3.16). E-L2: 8 FAIL (todos los casos con mensaje). Ambos se revirtieron con `git checkout` y se verificó que el archivo es idéntico a HEAD (`results/java-fallas-inyectadas.txt`).
- [ ] La cobertura de ramas real de la clase se reporta en REQ-07. **Diferido por diseño a REQ-07** (JaCoCo).

## Bitácora
- 2026-11-30 · **Contrato.** Se buscó en `keycloak/docs/.../organizations/`. `managing-domains.adoc` respalda C8 y C10, es decir, la restricción de dominio y "sin dominios no hay validación". El resto se marcó [Código], [Comentario] o [Suposición]. Ver `evidence/diseno-REQ-02-03-04.md` §2.1.
  **`user == null`, explícito:** la org se resuelve por sesión; un email en blanco da error; el dominio no se valida, porque `isManaged(null)` es falso (DT-3.15, EP-3.4).
- 2026-11-30 · **Decisión de dobles.** `UserProfileAttributeValidationContext` es el objeto **real**, no un mock, así que el oráculo lee el conjunto real de errores y desaparece la suposición sobre `addError`.
  `BuiltinValidators.emailValidator()` y `Organizations.*` van con `mockStatic`, que se cierra en `@AfterEach`.
  El estímulo es el `validate(...)` público, no `doValidate`. Así salió a la luz BV-3.3: con una lista vacía no se valida.
- 2026-11-30 · Se eliminó `delivery1/tests/java/org/keycloak/sq/logic/OrganizationMemberValidatorTest.java` (`git rm`). La copia nueva está en `delivery1/tests/java/org/keycloak/organization/validator/` (idéntica, verificada con `cmp`).
- 2026-11-30 · `docker compose run --rm java-tests test OrganizationMemberValidatorTest` → 24/24 en la primera corrida.
  Se repitió sin red y offline (`docker-compose.sin-red.yml`, `-o`) → 24/24, exit 0 (`results/java-tests-REQ-03-sin-red.log`).
- 2026-11-30 · `bash delivery1/scripts/inyectar-falla.sh E-L1 … mutaciones/E-L1-invertir-comparacion-dominio.py` → 6 FAIL, exit 1, revertido.
  Lo mismo con E-L2 (mensajes) → 8 FAIL, exit 1, revertido (`results/java-fallas-inyectadas.txt`).
- 2026-11-30 · IDs: se conservan DT-3.1…3.11 de este REQ.
  Casos nuevos: DT-3.12 (dominio ajeno), DT-3.13 (IdP home sin dominios), DT-3.14 (IDP_REVIEW sin dominios para el IdP), DT-3.15 (`user` null), DT-3.16 (dominio sin IdP, **hallazgo H-L1**), BV-3.3 (lista vacía) y EP-3.4 (`user` null con email en blanco).
  EP-3.2 se separó en EP-3.2 (deshabilitada) y EP-3.3 (habilitada).
- **Pendiente (REQ-08):** mostrar que DT-3.1/3.2/3.3/3.4/3.5/3.8/3.9/3.13/3.14/3.15, BV-3.3, EX-3.1 y EP-3.2/3.3 pueden ponerse en rojo. Están diseñados para eso (parten del arranque que sí produce error), pero E-L1/E-L2 no los tocan.
