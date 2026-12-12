# REQ-01 — Jeyson · Performance y escalabilidad

Las dos historias comparten el mismo script de carga; entre una y otra **solo cambia la población**. Por eso van con la misma persona.

Archivos propios: `quality/qs-1/` (el script, que también usa QS-2), `results/qs-1/`, `results/qs-2/`, `evidence/qs-1.md`, `evidence/qs-2.md` y `deploy/overlays/qs-2-*.yml`.

---

## HU-1 · Performance (QS-1)
**Como** miembro de una organización, **quiero** iniciar sesión y renovar mi sesión sin esperas perceptibles en un día normal, **para** entrar a mis aplicaciones sin que el servidor de identidad me frene.

**Riesgo.** Todas las aplicaciones dependen de este paso. Keycloak gasta la mayor parte de la CPU en el hash de la contraseña (`perf_recommendations.adoc:25`).

| Elemento | QS-1 |
|---|---|
| **Fuente** | 20 miembros de organizaciones, concurrentes |
| **Estímulo** | Peticiones de uso normal: 20 % login con contraseña, 60 % renovación de *token*, 20 % `userinfo`; 1 s de pausa entre peticiones; 60 s |
| **Artefacto** | El sistema desplegado, por su punto de entrada (endpoints OIDC del realm `team-f`) |
| **Entorno** | Operación normal: 1 instancia de Keycloak con 2 vCPU y 2 GB, 1.000 usuarios y 100 organizaciones, después del calentamiento |
| **Respuesta** | Las peticiones se procesan y cada miembro recibe su respuesta correcta |
| **Medida de la respuesta** | **p95 < 250 ms** y **errores de servidor < 0,1 %**. Fuente: SLO de ejemplo de Keycloak, `keycloak-service-level-indicators.adoc:59-67`. **[Suposición]**: se aplican a una corrida de 60 s medida en el cliente (la guía habla de 30 días medidos en el servidor) |

**Diseño de la prueba**
- Modelo de estímulo: carga cerrada. Enfoque: *load-driven*. Instrumento: k6, con los umbrales en `thresholds`.
- Calentamiento no medido: cada usuario virtual inicia sesión de forma escalonada y guarda su *token*. Si no, los logins simultáneos del arranque falsean la medida.
- Se reportan p95 por operación, errores y peticiones por segundo. El veredicto usa el p95 global.

**Tareas**
- [x] Aprobar o ajustar la mezcla y el umbral antes de correr. *(12-dic)*
- [ ] Script de carga con población, duración y umbrales.
- [ ] 3 corridas con datos reiniciados; la mediana es la línea base.
- [ ] Variación: 10.000 usuarios en el realm, con los otros cinco elementos iguales. ¿La demanda crece con los datos? Los datos se generan con `python scripts/generar-realm.py 10000 <carpeta>` y un overlay que monte esa carpeta en `/opt/keycloak/data/import` (arranque ≈ 60 s).

---

## HU-2 · Escalabilidad (QS-2)
**Como** responsable de la plataforma, **quiero** que el sistema absorba el pico de inicio de jornada, **para** que todas las organizaciones puedan entrar a la vez.

**Riesgo.** Los logins del pico llegan juntos y cada uno consume CPU. La guía pide 1 vCPU por cada 15 logins/s (`perf_recommendations.adoc:23`).

| Elemento | QS-2 |
|---|---|
| **Fuente** | 200 miembros de organizaciones, concurrentes |
| **Estímulo** | La misma mezcla de QS-1 (20 % login, 60 % renovación, 20 % `userinfo`; 1 s de pausa), en un pico de 60 s |
| **Artefacto** | El sistema desplegado, por su punto de entrada (endpoints OIDC del realm `team-f`) |
| **Entorno** | Operación pico: 1 instancia de Keycloak con 2 vCPU y 2 GB, 1.000 usuarios y 100 organizaciones, después del calentamiento |
| **Respuesta** | Las peticiones del pico se procesan sin degradar el servicio |
| **Medida de la respuesta** | **p95 < 250 ms** y **errores de servidor < 0,1 %**, igual que en QS-1. Fuente: los mismos SLO, que según su nota no dependen de la carga (`keycloak-service-level-indicators.adoc:45`). **[Suposición]**: la misma de QS-1, aplicarlos a 60 s medidos en el cliente |

**Hipótesis (no es un resultado).** 200 usuarios con 1 s de pausa generan hasta ≈ 200 peticiones/s, es decir ≈ 40 logins/s. Con 2 vCPU la guía predice ≈ 30. Se espera FAIL por CPU.

**Diseño de la prueba**
- Enfoque: *load-driven* para el veredicto y *limit-seeking* para encontrar la rodilla: 20, 50, 100, 200 y 400 usuarios (p95, errores, peticiones/s).
- Diagnóstico con `docker stats` durante la corrida: ¿quién está al límite, Keycloak, PostgreSQL o k6? Si es k6, la corrida no vale.

**Tácticas candidatas** (decide Jeyson, después del diagnóstico)

| Táctica | Categoría | Costo esperado | Cuidado |
|---|---|---|---|
| Subir a 4 vCPU | Gestionar recursos: aumentar recursos | Más CPU; el tope es una máquina | No depende de nadie: **empezar por aquí** |
| Réplicas tras el balanceador | Gestionar recursos: varias copias de cómputo (patrón: balanceador de carga) | Memoria, conexiones a la BD, caché distribuida | Reutilizar el overlay de QS-4 |
| Bajar el costo del hash | Controlar la demanda de recursos | **Debilita las contraseñas guardadas** | Solo con acuerdo de Diana |

**Tareas**
- [ ] Tabla de la rodilla y veredicto de QS-2 (3 corridas).
- [ ] Diagnóstico con evidencia de consumo.
- [ ] Táctica en `deploy/overlays/qs-2-<tactica>.yml`; repetir QS-2 con el mismo estímulo y umbral, y luego QS-1.
- [ ] `evidence/qs-1.md` y `evidence/qs-2.md`.

**Limitación que hay que declarar.** El generador comparte máquina con el sistema. Las cifras sirven para comparar configuraciones, no para prometer capacidad en producción.

## Bitácora
