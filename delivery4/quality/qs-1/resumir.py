"""Resume las corridas de QS-1 y QS-2.

    python quality/qs-1/resumir.py corrida <carpeta> <inicio_epoch> <exit_k6>   # escribe <carpeta>/resumen.txt
    python quality/qs-1/resumir.py total <carpeta>                              # escribe <carpeta>/resumen-3.txt

Exit: 0 PASS · 1 FAIL · 3 INCONCLUSO. El veredicto total sale de la mediana de las repeticiones.
"""
import csv
import json
import sys
from pathlib import Path
from statistics import mean, median

UMBRAL_ERRORES = 0.001
CODIGOS = {"PASS": 0, "FAIL": 1, "INCONCLUSO": 3}


def en_ventana(filas, inicio_epoch, resumen):
    desde = inicio_epoch + resumen["calentamiento_s"]
    hasta = desde + resumen["duracion_s"]
    return [fila for fila in filas if desde <= float(fila["epoch"]) <= hasta]


def leer_csv(archivo):
    if not archivo.exists():
        return []
    with archivo.open(encoding="utf-8") as manejador:
        return list(csv.DictReader(manejador))


def consumo(carpeta, inicio_epoch, resumen):
    """CPU y memoria por contenedor, solo con las muestras de la ventana medida."""
    por_contenedor = {}
    for fila in en_ventana(leer_csv(carpeta / "stats.csv"), inicio_epoch, resumen):
        por_contenedor.setdefault(fila["contenedor"], []).append(fila)
    lineas = []
    for contenedor, filas in sorted(por_contenedor.items()):
        porcentajes = [float(fila["cpu"].rstrip("%")) for fila in filas]
        lineas.append(f"  {contenedor}: CPU media {mean(porcentajes):.0f} %, máxima {max(porcentajes):.0f} % "
                      f"(100 % = 1 CPU); memoria {filas[-1]['memoria']}; {len(filas)} muestras")
    periodos = en_ventana(leer_csv(carpeta / "cpu-stat.csv"), inicio_epoch, resumen)
    for contenedor in sorted({fila["contenedor"] for fila in periodos}):
        filas = [fila for fila in periodos if fila["contenedor"] == contenedor]
        total = int(filas[-1]["nr_periods"]) - int(filas[0]["nr_periods"])
        frenados = int(filas[-1]["nr_throttled"]) - int(filas[0]["nr_throttled"])
        if total > 0:
            lineas.append(f"  {contenedor}: frenado por su límite de CPU en {100 * frenados / total:.0f} % de los periodos")
    return lineas


def corrida(carpeta, inicio_epoch, exit_k6):
    archivo = carpeta / "resumen.json"
    if exit_k6 not in (0, 99) or not archivo.exists():
        (carpeta / "resumen.txt").write_text(f"veredicto=INCONCLUSO (k6 terminó con {exit_k6})\n", encoding="utf-8")
        return "INCONCLUSO"
    resumen = json.loads(archivo.read_text(encoding="utf-8"))
    if resumen["respuestas_incorrectas"] or not resumen["peticiones"]:
        veredicto = "INCONCLUSO"
    else:
        veredicto = "PASS" if exit_k6 == 0 else "FAIL"
    duracion = resumen["duracion_s"]
    lineas = [
        f"veredicto={veredicto}",
        f"usuarios_virtuales={resumen['usuarios_virtuales']}",
        f"p95_ms={resumen['p95_ms']:.1f} (umbral < {resumen['umbral_p95_ms']:.0f})",
        f"errores_servidor={100 * resumen['errores_servidor']:.3f} % (umbral < {100 * UMBRAL_ERRORES} %)",
        f"respuestas_incorrectas={resumen['respuestas_incorrectas']}",
        f"peticiones={resumen['peticiones']} ({resumen['peticiones'] / duracion:.1f}/s), "
        f"logins/s={resumen['operaciones']['login']['peticiones'] / duracion:.1f}",
        "por operación:",
    ]
    lineas += [f"  {operacion}: p95 {datos['p95_ms']:.1f} ms, {datos['peticiones']} peticiones"
               for operacion, datos in resumen["operaciones"].items()]
    lineas += ["consumo en la ventana medida:"] + consumo(carpeta, inicio_epoch, resumen)
    (carpeta / "resumen.txt").write_text("\n".join(lineas) + "\n", encoding="utf-8")
    print("\n".join(lineas))
    return veredicto


def total(carpeta):
    repeticiones = sorted(ruta for ruta in carpeta.iterdir() if ruta.is_dir())
    textos = [(ruta / "resumen.txt").read_text(encoding="utf-8") for ruta in repeticiones]
    if not textos or any(texto.startswith("veredicto=INCONCLUSO") for texto in textos):
        veredicto, lineas = "INCONCLUSO", ["alguna repetición no es válida: ver su resumen.txt"]
    else:
        resumenes = [json.loads((ruta / "resumen.json").read_text(encoding="utf-8")) for ruta in repeticiones]
        lineas = []
        medianas = {}
        for nombre, extraer, escala in (
                ("p95_ms", lambda resumen: resumen["p95_ms"], 1),
                ("errores_servidor_%", lambda resumen: resumen["errores_servidor"], 100),
                ("peticiones_por_s", lambda resumen: resumen["peticiones"] / resumen["duracion_s"], 1),
                ("p95_login_ms", lambda resumen: resumen["operaciones"]["login"]["p95_ms"], 1),
                ("p95_renovacion_ms", lambda resumen: resumen["operaciones"]["renovacion"]["p95_ms"], 1),
                ("p95_userinfo_ms", lambda resumen: resumen["operaciones"]["userinfo"]["p95_ms"], 1)):
            valores = [extraer(resumen) for resumen in resumenes]
            medianas[nombre] = median(valores)
            detalle = ", ".join(f"{valor * escala:.3f}" if escala != 1 else f"{valor:.1f}" for valor in valores)
            lineas.append(f"{nombre}: {detalle} -> mediana {median(valores) * escala:.3f}")
        cumple = (medianas["p95_ms"] < resumenes[0]["umbral_p95_ms"]
                  and medianas["errores_servidor_%"] < UMBRAL_ERRORES)
        veredicto = "PASS" if cumple else "FAIL"
    lineas = [f"veredicto={veredicto} ({len(repeticiones)} repeticiones)"] + lineas
    (carpeta / "resumen-3.txt").write_text("\n".join(lineas) + "\n", encoding="utf-8")
    print("\n".join(lineas))
    return veredicto


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    if sys.argv[1] == "corrida":
        sys.exit(CODIGOS[corrida(Path(sys.argv[2]), float(sys.argv[3]), int(sys.argv[4]))])
    sys.exit(CODIGOS[total(Path(sys.argv[2]))])
