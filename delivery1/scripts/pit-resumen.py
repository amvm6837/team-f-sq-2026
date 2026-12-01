"""REQ-07 · Resume un mutations.xml de PIT por clase, separando métodos dentro y fuera del alcance.
Uso: python -I delivery1/scripts/pit-resumen.py <mutations.xml>"""
import sys, collections, xml.etree.ElementTree as ET

# Métodos bajo contrato (REQ-03/REQ-04). El resto de cada clase queda fuera del alcance.
ALCANCE = {
    "OrganizationMemberValidator": None,  # toda la clase
    "OrganizationResource": {"<init>", "get", "delete", "update"},
    "OrganizationsResource": {"<init>", "create", "get"},
}

rows = []
for m in ET.parse(sys.argv[1]).getroot().iter("mutation"):
    cls = m.findtext("mutatedClass").rsplit(".", 1)[-1]
    meth = m.findtext("mutatedMethod")
    scope = ALCANCE.get(cls)
    inside = scope is None or meth in scope
    rows.append(dict(cls=cls, meth=meth, line=int(m.findtext("lineNumber")), status=m.get("status"),
                     mutator=m.findtext("mutator").rsplit(".", 1)[-1], desc=m.findtext("description"),
                     killer=(m.findtext("killingTest") or ""), inside=inside))

def score(rs):
    k = sum(r["status"] in ("KILLED", "TIMED_OUT", "MEMORY_ERROR") for r in rs)
    return k, len(rs)

print("| Clase | Alcance | Mutantes | Muertos | Sobreviven | Sin cobertura | Mutation score |")
print("|---|---|---|---|---|---|---|")
for cls in ALCANCE:
    for inside in (True, False):
        rs = [r for r in rows if r["cls"] == cls and r["inside"] == inside]
        if not rs:
            continue
        k, n = score(rs)
        s = sum(r["status"] == "SURVIVED" for r in rs); nc = sum(r["status"] == "NO_COVERAGE" for r in rs)
        print(f"| {cls} | {'dentro' if inside else 'fuera'} | {n} | {k} | {s} | {nc} | {100*k//n if n else 0}% |")
ins = [r for r in rows if r["inside"]]
k, n = score(ins)
print(f"\nTOTAL dentro del alcance: {k}/{n} = {100*k/n:.1f}%   ·   TOTAL general: {score(rows)[0]}/{len(rows)}")
print("\n## Mutantes NO muertos dentro del alcance")
for r in sorted(ins, key=lambda r: (r["cls"], r["line"])):
    if r["status"] not in ("KILLED", "TIMED_OUT", "MEMORY_ERROR"):
        print(f"- {r['cls']}.{r['meth']} línea {r['line']} · {r['status']} · {r['mutator']} · {r['desc']}")
print("\n## Mutantes fuera del alcance (resumen por método)")
c = collections.Counter((r["cls"], r["meth"], r["status"]) for r in rows if not r["inside"])
for (cls, meth, st), n in sorted(c.items()):
    print(f"- {cls}.{meth}: {n} {st}")
