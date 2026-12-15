"""REQ-13 · Rellena las tablas de evidence/team-F-p2-es.md desde las evidencias y la corrida de referencia,
y cruza los IDs del documento con los veredictos del runner.

Uso (desde delivery2/):  python -I scripts/documento.py
Rellena los bloques <!-- INICIO:X --> ... <!-- FIN:X --> del documento:
  - tablas copiadas de evidence/*.md y results/cobertura-final.md (fuente única: si cambian, se regeneran);
  - VEREDICTOS, a partir de results/<REF>/resumen.txt.
Escribe results/req-13/trazabilidad.txt y termina con código 1 (sin tocar el documento) si:
  - algún ID de la tabla de diseño no tiene veredicto en la corrida de referencia, o al revés;
  - el texto del documento (fuera del bloque VEREDICTOS) no cita algún ID del runner, o cita un ID que el runner no tiene.
"""
import os
import re
import sys
sys.stdout.reconfigure(encoding="utf-8")

D2 = os.path.normpath(os.path.join(os.path.dirname(__file__), ".."))
EV = os.path.join(D2, "evidence")
DOC = os.path.join(EV, "team-F-p2-es.md")
REF = "20261201-193625"
RESUMEN = os.path.join(D2, "results", REF, "resumen.txt")
SALIDA = os.path.join(D2, "results", "req-13", "trazabilidad.txt")

read = lambda p: open(p, encoding="utf-8-sig").read()


def tabla(archivo, encabezado, n=1):
    """La n-ésima tabla Markdown que aparece después del encabezado (línea que empieza por `encabezado`)."""
    lineas = read(archivo).split("\n")
    i = next((k for k, l in enumerate(lineas) if l.startswith(encabezado)), None)
    if i is None:
        sys.exit(f"No se encontró el encabezado '{encabezado}' en {archivo}")
    nivel = len(encabezado) - len(encabezado.lstrip("#"))
    vistas, k = 0, i + 1
    while k < len(lineas):
        if re.match(r"#{1,%d} " % nivel, lineas[k]):
            break  # empezó otra sección del mismo nivel o superior
        if lineas[k].startswith("|"):
            bloque = []
            while k < len(lineas) and lineas[k].startswith("|"):
                bloque.append(lineas[k])
                k += 1
            vistas += 1
            if vistas == n:
                return "\n".join(bloque)
        k += 1
    sys.exit(f"No hay tabla n.º {n} bajo '{encabezado}' en {archivo}")


ev = lambda f: os.path.join(EV, f)
cob = os.path.join(D2, "results", "cobertura-final.md")

BLOQUES = {
    "COMPONENTES": (ev("estructura-REQ-02.md"), "## 2. Componentes", 1),
    "CONECTORES": (ev("estructura-REQ-02.md"), "## 3. Tabla de conectores", 1),
    "SELECCION": (ev("estructura-REQ-02.md"), "## 4. Selección", 1),
    "SUSTITUTOS": (ev("estructura-REQ-02.md"), "## 5. Sustitutos", 1),
    "RESIDUAL": (ev("estructura-REQ-02.md"), "## 6. Riesgo residual", 1),
    "FUENTES": (ev("contratos-REQ-03.md"), "## 0. Cómo leer", 1),
    "ESTRATEGIA": (ev("contratos-REQ-03.md"), "## 1. Estrategia", 1),
    "K1": (ev("contratos-REQ-03.md"), "## 2. Contrato de K1", 1),
    "K2-OPS": (ev("contratos-REQ-03.md"), "### 3.1", 1),
    "K2-TRANS": (ev("contratos-REQ-03.md"), "### 3.2", 1),
    "K3": (ev("contratos-REQ-03.md"), "## 4. Contrato de K3", 1),
    "K4": (ev("contratos-REQ-03.md"), "## 5. Contrato de K4", 1),
    "CASOS-S1": (ev("diseno-casos-REQ-04.md"), "### S1 —", 1),
    "CASOS-S3": (ev("diseno-casos-REQ-04.md"), "### S3 —", 1),
    "CASOS-S4": (ev("diseno-casos-REQ-04.md"), "### S4 —", 1),
    "CASOS-S2": (ev("diseno-casos-REQ-04.md"), "### S2 —", 1),
    "CASOS-B": (ev("diseno-casos-REQ-04.md"), "### Flujos de negocio", 1),
    "MINIMOS": (ev("diseno-casos-REQ-04.md"), "## 3. Mínimos del PDF", 1),
    "TRAZ-CLAUSULAS": (ev("diseno-casos-REQ-04.md"), "## 4. Trazabilidad", 1),
    "COB-K2": (cob, "## K2", 1),
    "COB-K1": (cob, "## K1", 1),
    "COB-K3": (cob, "## K3", 1),
    "COB-K4": (cob, "## K4", 1),
    "COB-FLUJOS": (cob, "## Flujos", 1),
    "COB-MATRIZ": (cob, "## Matriz conector", 1),
    "DEFECTOS": (ev("adecuacion-REQ-12.md"), "## 3. Detección", 1),
    "REFUERZO": (ev("adecuacion-REQ-12.md"), "### Refuerzo de X5", 1),
    "CIERRE": (ev("adecuacion-REQ-12.md"), "## 4. Lo que cada", 1),
}

# ---------------------------------------------------------------- veredictos de la corrida de referencia
veredictos, suite = [], None
for linea in read(RESUMEN).split("\n"):
    m = re.match(r"=== Suite (\S+) : (\S+)\s+\((.*?)\)", linea)
    if m:
        suite = m.group(1)
        continue
    m = re.match(r"(PASS|FAIL|ERROR) (\S+?)(?: (\[H-[^\]]+\]))? (.*)$", linea)
    if m and suite:
        desc = re.sub(r'\s+\S+ \["[^"]+"\]$', "", m.group(4))  # quita el sufijo de parámetros de JUnit
        veredictos.append((suite, m.group(1), m.group(2), m.group(3) or "", desc))

base = lambda i: re.sub(r"(\[.*\]|\.fix|b)$", "", i) if i != "C-T.fix" else "C-T"


def bloque_veredictos():
    filas = ["| Suite | Veredicto | ID | Hallazgo | Descripción (tal como la imprime el runner) |", "|---|---|---|---|---|"]
    for s, v, i, h, d in veredictos:
        filas.append(f"| {s} | **{v}** | {i.replace('[', '[')} | {h.strip('[]')} | {d.replace('|', '/')} |")
    return "\n".join(filas)


contenido = {k: tabla(*v) for k, v in BLOQUES.items()}
contenido["VEREDICTOS"] = bloque_veredictos()

doc = read(DOC)
for nombre, texto in contenido.items():
    patron = re.compile(r"(<!-- INICIO:%s -->\n).*?(<!-- FIN:%s -->)" % (re.escape(nombre), re.escape(nombre)), re.S)
    if not patron.search(doc):
        sys.exit(f"Falta el bloque {nombre} en {DOC}")
    doc = patron.sub(lambda m: m.group(1) + texto + "\n" + m.group(2), doc)

# ---------------------------------------------------------------- trazabilidad
ID_RE = r"(?<![\w.-])(C-T(?:\.fix)?|D1[0-5]|D[1-9]|M[1-8]|I[1-7]|C[1-8]b?|A[1-3]|B[1-5])(?![\w-])"
ids_runner = {i for _, _, i, _, _ in veredictos}
ids_runner_base = {re.sub(r"\[.*\]$", "", i) for i in ids_runner}
diseno = "\n".join(contenido[k] for k in ("CASOS-S1", "CASOS-S3", "CASOS-S4", "CASOS-S2", "CASOS-B"))
ids_diseno = {m.group(1) for m in re.finditer(r"^\| (C-T|[DMICAB]\d+) \|", diseno, re.M)}
sin_veredicto = sorted(ids_diseno - {base(i) for i in ids_runner})
sin_diseno = sorted({base(i) for i in ids_runner} - ids_diseno)

texto = re.sub(r"<!-- INICIO:VEREDICTOS -->.*?<!-- FIN:VEREDICTOS -->", "", doc, flags=re.S)
citados = set(re.findall(ID_RE, texto))
no_citados = sorted(ids_runner_base - citados)
huerfanos = sorted(citados - ids_runner_base)

conteo = {}
for s, v, *_ in veredictos:
    conteo.setdefault(s, {"PASS": 0, "FAIL": 0, "ERROR": 0})[v] += 1
tot = {v: sum(c[v] for c in conteo.values()) for v in ("PASS", "FAIL", "ERROR")}

os.makedirs(os.path.dirname(SALIDA), exist_ok=True)
with open(SALIDA, "w", encoding="utf-8") as f:
    f.write(f"# REQ-13 · Cruce documento ↔ runner. Corrida de referencia: results/{REF}/resumen.txt\n")
    f.write(f"veredictos={len(veredictos)} PASS={tot['PASS']} FAIL={tot['FAIL']} ERROR={tot['ERROR']}\n")
    for s, c in conteo.items():
        f.write(f"  {s}: {c}\n")
    f.write(f"casos en la tabla de diseño (§5)={len(ids_diseno)}\n")
    f.write(f"IDs distintos en el runner (con variantes)={len(ids_runner)}; sin variantes={len(ids_runner_base)}\n")
    f.write(f"casos de diseño sin veredicto: {sin_veredicto or 'ninguno'}\n")
    f.write(f"veredictos sin caso de diseño: {sin_diseno or 'ninguno'}\n")
    f.write(f"IDs del runner que el texto no cita (fuera de la tabla de veredictos): {no_citados or 'ninguno'}\n")
    f.write(f"IDs citados en el texto que el runner no tiene: {huerfanos or 'ninguno'}\n")
    ok = not (sin_veredicto or sin_diseno or no_citados or huerfanos)
    f.write(f"resultado={'OK' if ok else 'FALLA'}\n")
print(read(SALIDA))
if not ok:
    sys.exit(1)
open(DOC, "w", encoding="utf-8").write(doc)
print(f"Documento actualizado: {DOC}")
