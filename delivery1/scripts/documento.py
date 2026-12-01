"""REQ-09 · Genera las tablas del documento a partir de los resultados reales y verifica la trazabilidad.

Uso (desde la raíz del repo):  python -I delivery1/scripts/documento.py
Rellena, en delivery1/evidence/team-F-p1-es.md, los bloques entre <!-- INICIO:X --> y <!-- FIN:X -->:
  TABLA-CASOS, RESUMEN-EJECUCION, EXPERIMENTOS, TRAZABILIDAD.
Termina con código 1 (y no escribe) si hay IDs huérfanos en cualquier dirección:
  catálogo (casos.py) <-> tests en el código <-> veredictos de la corrida de referencia,
o si algún caso no tiene al menos una falla inyectada que lo haya puesto en rojo.
"""
import glob
import os
import re
import runpy
import sys
import xml.etree.ElementTree as ET
from collections import defaultdict

D1 = os.path.normpath(os.path.join(os.path.dirname(__file__), ".."))
KC = os.path.normpath(os.path.join(D1, "..", "keycloak"))
DOC = os.path.join(D1, "evidence", "team-F-p1-es.md")
REF = os.path.join(D1, "results", "20261130-201951", "resumen.txt")   # corrida de referencia (código intacto)
ID = r"(?:EP|EX|BV|DT|ST)-\d+\.\d+"

casos_mod = runpy.run_path(os.path.join(D1, "scripts", "casos.py"))
CASOS, TIER = casos_mod["CASOS"], casos_mod["TIER"]
java_ids = runpy.run_path(os.path.join(D1, "scripts", "java-ids.py"))["mapa"]()
read = lambda p: open(p, encoding="utf-8-sig", errors="replace").read()
esc = lambda s: str(s).replace("|", "\\|")
nb = lambda i: f'<span style="white-space:nowrap">{i}</span>'   # el ID no se corta en el guion (PDF)

# ---------------------------------------------------------------- dónde vive cada test
ubic = {}
for f in sorted(glob.glob(os.path.join(D1, "tests", "sql", "[0-9]*.sql"))):
    for i in re.findall(r"sq_case\('(" + ID + r")'", read(f)):
        ubic[i] = f"tests/sql/{os.path.basename(f)}"
for (cls, meth, inv), i in java_ids.items():
    ubic[i] = f"{cls}#{meth}" + (f"[{inv}]" if inv else "")
ui_src = read(os.path.join(KC, "js", "apps", "admin-ui", "src", "organizations", "DetailOrganization.test.tsx"))
for i in re.findall(r'it\("(' + ID + r')', ui_src) + re.findall(r'\["(' + ID + r')",', ui_src):
    ubic[i] = "DetailOrganization.test.tsx"

# ---------------------------------------------------------------- veredictos de la corrida de referencia
ver, ref_lines = {}, read(REF).splitlines()
for l in ref_lines:
    m = re.match(r"^(PASS|FAIL|ERROR) (" + ID + r") ", l)
    if m:
        ver[m.group(2)] = m.group(1)

# ---------------------------------------------------------------- fallas inyectadas que ponen cada caso en rojo
rojo = defaultdict(set)
# PIT (matriz completa)
for mu in ET.parse(os.path.join(D1, "results", "pit-matriz", "mutations.xml")).getroot().iter("mutation"):
    abrev = {"OrganizationMemberValidator": "Validator", "OrganizationResource": "OrgRes", "OrganizationsResource": "OrgsRes"}
    cls = mu.findtext('mutatedClass').rsplit('.', 1)[-1]
    tag = f"PIT {abrev.get(cls, cls)}:{mu.findtext('lineNumber')}"
    for t in (mu.findtext("killingTests") or "").split("|"):
        c = re.search(r"\[class:[\w.]*?\.(\w+)\]", t); me = re.search(r"\[(?:method|test-template):(\w+)\(", t)
        inv = re.search(r"invocation:#(\d+)", t)
        if c and me:
            i = java_ids.get((c.group(1), me.group(1), int(inv.group(1)) if inv else None))
            if i:
                rojo[i].add(tag)
# mutantes del esquema (relajan y sobre-restringen)
for f in ("mutacion-esquema-despues.txt", os.path.join("experiments", "mutacion-esquema-aceptados.txt")):
    for mid, killers in re.findall(r"^\| ((?:M-D|A-)\d+) \|[^|]*\| MUERTO \| ([^|]+) \|", read(os.path.join(D1, "results", f)), re.M):
        for i in re.findall(ID, killers):
            rojo[i].add(mid)
# mutaciones de UI
ui_txt = read(os.path.join(D1, "results", "ui-fallas-inyectadas.txt"))
for blk in re.split(r"(?m)^=== Experimento ", ui_txt)[1:]:
    eid = blk.split()[0]
    for i in re.findall(r"^ × .*?> (" + ID + r") ", blk, re.M):
        rojo[i].add(eid)
# experimentos FX (solo los CONFIRMADOS)
fx_rows = []
for f in sorted(glob.glob(os.path.join(D1, "results", "experiments", "FX-*.txt")),
                key=lambda p: int(re.search(r"FX-(\d+)", p).group(1))):
    t = read(f)
    g = lambda k: (re.search(r"^" + k + r":\s*(.*)$", t, re.M) or [None, ""])[1].strip()
    fx = os.path.basename(f)[:-4]
    obs = g(r"Rojo observado \(FAIL o ERROR\)")
    confirmado = "VEREDICTO DEL EXPERIMENTO: CONFIRMADO" in t
    rev = []
    if "idéntico a HEAD" in t: rev.append("producción = HEAD")
    if "SCHEMA-CHECK PASS" in t: rev.append("schema-check 25/25")
    if "restaurado byte a byte" in t: rev.append("test restaurado")
    if "reinstalado" in t: rev.append("server-spi reinstalado")
    extra = ""
    if fx == "FX-9":
        extra = " · runner antiguo: Logic **PASS**" if "PASS (con la falla aplicada)" in t else " · runner antiguo: ?"
    fx_rows.append((fx, g("Componente"), g("Cambio"), g("Deben fallar"), obs + extra,
                    "CONFIRMADO" if confirmado else "NO CONFIRMADO", ", ".join(rev) or "—"))
    if confirmado:
        for i in re.findall(ID, obs):
            rojo[i].add(fx)

# ---------------------------------------------------------------- verificación de huérfanos
cat = [c[0] for c in CASOS]
problemas = []
for nombre, conj in (("tests en el código", set(ubic)), ("veredictos de referencia", set(ver))):
    if set(cat) - conj: problemas.append(f"en el catálogo pero no en {nombre}: {sorted(set(cat) - conj)}")
    if conj - set(cat): problemas.append(f"en {nombre} pero no en el catálogo: {sorted(conj - set(cat))}")
if len(cat) != len(set(cat)): problemas.append("IDs repetidos en el catálogo")
no_pass = sorted(i for i in cat if ver.get(i) != "PASS")
if no_pass: problemas.append(f"casos que no están en PASS en la referencia: {no_pass}")
sin_rojo = sorted(i for i in cat if not rojo[i])
if sin_rojo: problemas.append(f"casos sin una falla inyectada que los ponga en rojo: {sin_rojo}")
print(f"catálogo {len(cat)} · tests {len(ubic)} · veredictos {len(ver)} · con rojo demostrado {sum(1 for i in cat if rojo[i])}")
if problemas:
    print("TRAZABILIDAD INCOMPLETA:\n  " + "\n  ".join(problemas))
    sys.exit(1)

# ---------------------------------------------------------------- bloques del documento
def orden(i):
    return [int(x) for x in re.findall(r"\d+", i)]

tabla_casos = ["| ID | Tier | Componente | Condición | Técnica | Entradas | Resultado esperado |", "|---|---|---|---|---|---|---|"]
for i, comp, cond, tec, ent, esp in CASOS:
    tabla_casos.append(f"| {nb(i)} | {TIER[comp]} | {esc(comp)} | {esc(cond)} | {tec} | {esc(ent)} | {esc(esp)} |")

resumen = ["```text"] + [l for l in ref_lines if l.startswith("===")] + ["```", "",
           "Extracto de veredictos por test (la lista completa de 114 líneas está en el archivo fuente y en el anexo A):", "",
           "```text"]
resumen += [l for l in ref_lines if re.match(r"^PASS (DT-1\.1|EX-2\.8|DT-3\.7|DT-3\.11|DT-5\.2|DT-4\.2|EX-6\.2|DT-6\.1) ", l)]
resumen += ["```"]

tabla_fx = ["| ID | Componente | Cambio exacto | Deben fallar | Rojo observado (FAIL o ERROR) | Veredicto | Reversión verificada |", "|---|---|---|---|---|---|---|"]
for r in fx_rows:
    tabla_fx.append("| " + " | ".join([nb(r[0])] + [esc(x) for x in r[1:]]) + " |")
tabla_fx += ["", f"Salida completa de cada experimento: `results/experiments/FX-n.txt`. Definiciones: `delivery1/experiments/`."]

traz = ["| ID | Test (archivo o clase#método) | Veredicto | Fallas inyectadas que lo ponen en rojo |", "|---|---|---|---|"]
TORDEN = {"datos": 0, "lógica": 1, "API": 2, "UI": 3}
comp_de = {c[0]: c[1] for c in CASOS}
for i in sorted(cat, key=lambda x: (TORDEN[TIER[comp_de[x]]], comp_de[x], x[:2], orden(x))):
    fx = sorted(rojo[i], key=lambda s: (not s.startswith("FX"), s))
    shown = ", ".join(fx[:6]) + (f" (+{len(fx) - 6})" if len(fx) > 6 else "")
    traz.append(f"| {nb(i)} | `{ubic[i]}` | {ver[i]} | {esc(shown)} |")
traz += ["", f"**Control:** {len(cat)} IDs en el catálogo = {len(ubic)} tests en el código = {len(ver)} veredictos en la referencia; "
         f"0 huérfanos; {sum(1 for i in cat if rojo[i])}/{len(cat)} casos con al menos una falla inyectada que los puso en rojo. "
         "Leyenda: `FX-n` experimento de §7.4; `PIT Clase:línea` mutante de PIT (matriz completa; Validator = OrganizationMemberValidator, OrgRes = OrganizationResource, OrgsRes = OrganizationsResource); `M-Dnn` mutante del esquema; "
         "`A-nn` mutante sobre-restrictivo del esquema; `E-Un` mutación de la UI."]

doc = read(DOC)
for marca, cuerpo in (("TABLA-CASOS", tabla_casos), ("RESUMEN-EJECUCION", resumen), ("EXPERIMENTOS", tabla_fx), ("TRAZABILIDAD", traz)):
    doc, n = re.subn(r"(<!-- INICIO:" + marca + r" -->\n)[\s\S]*?(<!-- FIN:" + marca + r" -->)",
                     lambda m: m.group(1) + "\n".join(cuerpo) + "\n" + m.group(2), doc)
    assert n == 1, marca
open(DOC, "w", encoding="utf-8", newline="\n").write(doc)
print(f"documento actualizado: {DOC}")
