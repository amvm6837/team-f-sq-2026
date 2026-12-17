# QS-5 · Integrabilidad — evidencia

Escenario y umbral: [`REQ-03-juan.md`](../requirements/REQ-03-juan.md), HU-5. Responsable: Juan. Fecha: 2026-12-12.

**En una frase.** Seguir la guía de Keycloak integra la aplicación nueva, pero cambia el formato del *token* de las demás. Si cada aplicación trae su propio *mapper*, recibe sus datos y nadie más se entera.

## Cómo se ejecuta
Sobre un sistema recién desplegado:
```bash
python quality/qs-5/integrar.py portal-b2b  guia   results/qs-5/<fecha>   # vía de la guía
python quality/qs-5/integrar.py facturacion propio results/qs-5/<fecha>   # táctica, segunda aplicación
```
Los contratos se escribieron **antes** de integrar: `quality/qs-5/contratos/`.

## Resultados
| Medida | Umbral | `portal-b2b`, vía de la guía | `facturacion`, *mapper* propio | `portal-b2b`, *scope* propio |
|---|---|---|---|---|
| Datos del contrato | 3 de 3 | 3 de 3 | 3 de 3 | 3 de 3 |
| Archivos de Keycloak modificados | 0 | 0 | 0 | 0 |
| Reinicios | 0 | 0 | 0 | 0 |
| Objetos creados o modificados | ≤ 3 | 2 | 2 | 3 |
| Cambios en el *token* de `sq-login` | 0 | **2** | 0 | 0 |
| **Veredicto** | | **FAIL** | **PASS** | PASS, con una desviación |
| Carpeta en `results/qs-5/` | | `20261212-132853-…` | `20261212-133200-…` | `20261212-133058-…` |

El veredicto después de la táctica es el de **`facturacion`**: otra aplicación, otro contrato, mismo umbral. Pasos: 2 llamadas a la API en la vía de la guía, 1 con *mapper* propio y 3 más consultas con *scope* propio; menos de 1 s en todos los casos.

**Qué le pasó a `sq-login`.** Sin tocarlo, su *claim* `organization` cambió de tipo en el *ID token* y en el *access token*:
```
antes:    ["org-001"]
después:  {"org-001": {"plan": ["premium"], "id": "08099b66-…"}}
```
Una aplicación que espera una lista deja de entenderlo. Además, empieza a recibir **todos** los atributos de la organización, incluidos los que se agreguen en el futuro.

## Diagnóstico
El *mapper* vive en el *scope* `organization`, que es uno solo para todo el realm y se asigna a cada cliente nuevo. Es una interfaz compartida: adaptarla para un consumidor la cambia para todos. La guía indica editar ese *mapper* sin advertirlo (`mapping-organization-claims.adoc:28`).

## Táctica
**Limitar dependencias: encapsular** (Bass et al., integrabilidad). Cada aplicación lleva un *mapper* propio dentro de su cliente y el *scope* compartido no se toca.

**Dónde no alcanza.** Si la aplicación exige el *claim* con el nombre `organization`, el *mapper* propio y el compartido escriben en el mismo lugar y Keycloak los mezcla: `[{"org-001": {…}}, "org-001"]`. Resultado: 0 de 3 datos, **FAIL** (`20261212-132955-portal-b2b-propio`). Ese caso se resuelve con un *scope* propio que la aplicación pide en lugar del compartido. Cumple las cinco medidas, pero se aparta del contrato en un punto: pide `openid organizacion-portal-b2b`, no `openid organization`.

**Regla para el equipo:** *mapper* propio con *claim* propio; *scope* propio solo si el nombre `organization` es obligatorio; nunca editar el compartido.

**Costo.** Uno o dos objetos más por aplicación, y la misma regla repetida en cada una: un cambio común hay que hacerlo en todas. `facturacion` recibe además el *claim* `organization` simple, que no usa.

## Regresión con la táctica activa
Suite de D3 igual a su referencia (`results/regresion/20261212-133204/`). También pasa sobre las dos instancias de QS-4. Faltan QS-1, QS-2 y QS-3.

## Correcciones a la medición
La primera versión del script contó 9 objetos en lugar de 3 en `20261212-132409-portal-b2b-scope` y dio un **falso FAIL**. Keycloak devolvía la misma lista de *scopes* en otro orden y se contaba como cambio. Se comprobó capturando los campos que diferían, se corrigió la comparación y **se repitieron los cuatro ensayos**; la tabla usa solo los nuevos. Los veredictos de los otros tres no cambiaron.

## Limitaciones
- Las aplicaciones son contratos verificados por un script, no programas reales.
- El login usa usuario y contraseña directos (*direct grant*), no el navegador.
- Se probó con un usuario que pertenece a una sola organización.
- Los umbrales son una suposición del equipo.
