# Experimentos de inyección de fallas (REQ-08)

"Romper algo a propósito y observar", como en E1.1/E2.1/E3.1 del Laboratorio 1.
Cada experimento cambia **una** cosa del componente (o del test, en FX-3), ejecuta el comando único de REQ-06 y comprueba que los tests esperados se ponen en rojo.
Después **revierte** y verifica la reversión.

```bash
bash delivery1/experiments/run-experiment.sh FX-4            # uno (desde la raíz del repo, Git Bash o Linux)
bash delivery1/experiments/run-experiment.sh todos            # los 15 (~15 min con el entorno caliente)
bash delivery1/experiments/run-experiment.sh restaurar        # recuperación si algo se interrumpió de golpe
```

Salida de cada uno: `results/experiments/FX-n.txt`.
Contiene la definición, el diff aplicado, el resumen del runner, el veredicto (`CONFIRMADO` / `NO CONFIRMADO`) y la verificación de la reversión.

## Definición (`FX-n.env`)

| Variable | Significado |
|---|---|
| `ID`, `COMPONENTE`, `CAMBIO` | Qué se rompe y dónde (con número de línea) |
| `DEBEN_FALLAR` | IDs que deben quedar en rojo (FAIL o ERROR). `ESPERA="VERDE"` en FX-3, que demuestra lo contrario |
| `TIER` | Tier del runner que se ejecuta (`datos`, `logica`, `api`, `ui`) |
| `ARCHIVO` + `PARCHE` | Archivo de producción (relativo a `keycloak/`) y parche de reemplazo exacto en `parches/` |
| `SQL_APLICAR` / `SQL_REVERTIR` | Cambio del esquema en la BD de prueba y su reversión |
| `TEST_ARCHIVO` + `TEST_PARCHE` | Cambio de un test (solo en FX-3, para quitar el oráculo). Se restaura byte a byte |
| `TIPO="runner-antiguo"` | Solo FX-9: ejecuta además el runner de la entrega original, extraído de `git HEAD` |
| `ANTES_DE_EJECUTAR` / `DESPUES_DE_REVERTIR` | Comandos extra; FX-13 reinstala `server-spi` en el volumen `m2-cache` antes y después |

Los parches son pares `("texto original exacto", "texto nuevo")`, aplicados por `scripts/aplicar-parche.py`, que adapta a CRLF.
No se usan diffs unificados porque la copia de Keycloak tiene CRLF (`core.autocrlf=true`) y `git apply` falla con finales mixtos.

## Garantías y límites

- **Reversión siempre.** `trap EXIT` cubre errores, `Ctrl+C` y SIGTERM. El archivo de producción se restaura con `git checkout` y se verifica contra HEAD; el esquema, con `schema-check`; el test, con `cmp`.
- **Límite comprobado (2026-11-30).** Un **SIGKILL** no ejecuta ningún trap. Al matarse el proceso a mitad de FX-4 quedaron `OrganizationMemberValidator.java` mutado y un contenedor huérfano.
  Por eso el driver **aborta** si el archivo ya tiene cambios antes de aplicar, y existe el modo `restaurar`.
- **Corrida fresca.** El driver exige que `results/latest/` cambie de corrida. Si el runner no llega a ejecutarse, el experimento no puede leer un resumen viejo y salir "CONFIRMADO".
- **Rojo = FAIL o ERROR.** Una excepción inesperada (ERROR) también revela la falla. En FX-10, la mutación produce un NPE y DT-3.1 queda en ERROR.

## Experimentos

FX-1…FX-9 son los mínimos de REQ-08. FX-10…FX-15 completan la demostración de que **todo** caso puede fallar, para los casos que ni PIT ni los experimentos anteriores ponían en rojo.
El resultado de cada uno está en el documento (§7.4) y en `results/experiments/`.
