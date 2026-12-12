# QS-4 · Deployabilidad — evidencia

Escenario y umbral: [`REQ-03-juan.md`](../requirements/REQ-03-juan.md), HU-4. Responsable: Juan. Fecha: 2026-12-12.

**En una frase.** Con una instancia, activar métricas deja a todos sin login unos 15 s. Con dos instancias reemplazadas de a una, no falla ningún login, a cambio del doble de memoria y un despliegue cuatro veces más lento.

## Cómo se ejecuta
```bash
bash quality/qs-4/correr.sh base                       # antes: 3 repeticiones, ≈ 6 min
bash quality/qs-4/correr.sh replicas                   # táctica, mismo cambio, ≈ 9 min
bash quality/qs-4/correr.sh replicas qs-4-log-json     # táctica, segundo cambio de la misma clase
```
Cada repetición parte de datos nuevos. `observador.py` inicia una sesión cada 500 ms desde 10 s antes hasta 10 s después; cada login sale a su hora aunque el anterior siga esperando.

## Resultados
| Configuración | Cambio | Logins fallidos (3 rep.) | Mediana | Duración del despliegue | Veredicto | Carpeta en `results/qs-4/` |
|---|---|---|---|---|---|---|
| Base, 1 instancia | Métricas | 30, 31, 31 | 31 | 18 s | **FAIL** | `20261212-123057-base-qs-4-metricas` |
| Táctica, versión 1 | Métricas | 0, **1**, 0 | 0 | 80–81 s | **FAIL** | `20261212-124045-replicas-qs-4-metricas` |
| Táctica, versión 1 | Registros en JSON | 0, 0, 0 | 0 | 80 s | PASS | `20261212-124950-replicas-qs-4-log-json` |
| **Táctica, versión 2** | Métricas | 0, 0, 0 | 0 | 79–80 s | **PASS** | `20261212-130147-replicas-qs-4-metricas` |
| **Táctica, versión 2** | Registros en JSON | 0, 0, 0 | 0 | 80 s | **PASS** | `20261212-131044-replicas-qs-4-log-json` |

El umbral es 0 en **cada** repetición, no en la mediana. Umbrales restantes: 1 comando y ≤ 5 min, cumplidos en todas. El cambio quedó activo en todas las instancias (`cambio-activo.txt`). En las corridas con táctica, una sesión abierta antes del despliegue se renovó después.

## Diagnóstico
- **Base.** Hay una sola instancia y activar métricas obliga a recrearla. Entre que se apaga la vieja y responde la nueva no hay quién atienda: unos 15 s de 503.
- **Táctica, versión 1.** HAProxy daba por sana a una instancia apenas aparecía en el DNS, antes del primer chequeo. En `20261212-125955-diagnostico-lb/lb.log` se ve completo: `UP` a las 18:00:58.066, login enviado a las 18:00:58.316, primer chequeo fallido a las 18:00:58.502. Ese login terminó en 503.

## Táctica
**Rolling upgrade** (Bass et al., deployabilidad: gestionar el pipeline de despliegue, con despliegue gradual y comandos en un script). Archivos: `deploy/overlays/qs-4-replicas.yml`, `deploy/overlays/qs-4-haproxy.cfg` y `quality/qs-4/desplegar-progresivo.sh`.

1. El script pregunta a Keycloak si el cambio admite convivir con la configuración vieja (`update-compatibility check`). Si no, no toca nada.
2. Arranca una instancia nueva, espera a que esté sana y retira una vieja. Repite.
3. La que sale se declara "no lista" y sigue atendiendo 10 s (`KC_SHUTDOWN_DELAY`), para que HAProxy deje de enviarle tráfico.
4. *(Versión 2)* La que entra empieza fuera de servicio hasta pasar su primer chequeo (`init-state down`).

El fallo de la versión 1 era esporádico, así que 6 corridas limpias no bastan como prueba. En los seis `lb.log` de la versión 2, **ningún** login llegó a una instancia sin un chequeo correcto previo.

**Costo**
- Memoria: 592 y 730 MiB por instancia (`…-regresion-sobre-replicas/memoria.txt`), y una tercera instancia durante el despliegue.
- El despliegue pasa de 18 a 80 s.
- Conexiones: cada instancia puede abrir hasta 100 (`DatabaseOptions.java:97`) y PostgreSQL acepta 100 en total. En reposo hay 7. **Con carga alta podrían agotarse**: limitar `KC_DB_POOL_MAX_SIZE` antes de usar este overlay en QS-2.
- Más piezas que mantener: caché en clúster y un script propio.

## Regresión con la táctica activa
Sobre dos instancias: chequeo de la base, tácticas de QS-5 y QS-6 en PASS (`results/qs-4/*-regresion-sobre-replicas/`), y suite de D3 igual a su referencia (`results/regresion/20261212-133356/`). **Faltan QS-1, QS-2 y QS-3**, que aún no tienen prueba.

## Limitaciones
- El cliente hace 2 logins por segundo: demuestra continuidad, no capacidad durante el despliegue.
- Solo cubre cambios de configuración de Keycloak que su chequeo acepte. No cubre cambios de versión, de base de datos ni del balanceador, que sigue siendo un punto único de fallo.
- No se midió el paso inicial de una a dos instancias.
- La comprobación de la sesión se agregó después de las corridas de la base; el estímulo y el umbral no cambiaron.
- En la máquina corrían otros contenedores ajenos (`entorno-antes.txt`).
