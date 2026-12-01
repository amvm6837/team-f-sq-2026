"""REQ-07 · Cobertura JaCoCo por clase, total y restringida a los métodos bajo contrato.
Uso: python -I delivery1/scripts/jacoco-alcance.py <jacoco.xml>"""
import sys, xml.etree.ElementTree as ET
ALCANCE = {"OrganizationMemberValidator": None,
           "OrganizationResource": {"<init>", "get", "delete", "update"},
           "OrganizationsResource": {"<init>", "create", "get"}}
r = ET.parse(sys.argv[1]).getroot()
print("| Clase | Ramas (clase completa) | Líneas (clase completa) | Ramas (métodos en alcance) | Líneas (métodos en alcance) |")
print("|---|---|---|---|---|")
for cls in r.iter("class"):
    name = cls.get("name").rsplit("/", 1)[-1]
    scope = ALCANCE[name]
    tot = {}; ins = {}
    for m in cls.iter("method"):
        inside = scope is None or m.get("name") in scope
        for c in m.findall("counter"):
            t = c.get("type"); mi, co = int(c.get("missed")), int(c.get("covered"))
            a = tot.setdefault(t, [0, 0]); a[0] += mi; a[1] += co
            if inside:
                b = ins.setdefault(t, [0, 0]); b[0] += mi; b[1] += co
    # Totales de la clase: los contadores propios de <class> (sumar métodos duplicaría las líneas de lambdas).
    tot = {c.get("type"): [int(c.get("missed")), int(c.get("covered"))] for c in cls.findall("counter")}
    if scope is None:
        ins = tot
    f = lambda d, t: (lambda mi, co: f"{co}/{mi+co} ({100*co/(mi+co):.1f}%)" if mi + co else "—")(*d.get(t, [0, 0]))
    print(f"| {name} | {f(tot,'BRANCH')} | {f(tot,'LINE')} | {f(ins,'BRANCH')} | {f(ins,'LINE')} |")
