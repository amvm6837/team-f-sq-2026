"""Matriz test × corrida a partir de los veredictos.txt de cada corrida (evidencia de "cada test se vio fallar").

    python scripts/matriz-experimentos.py <suite> <corrida-intacta-1> [<corrida-intacta-2> …] > results/<suite>/matriz-experimentos.txt

Columnas: las corridas intactas indicadas + todas las results/<suite>/2*-E* (experimentos).
"""
import glob, os, re, sys

suite, intactas = sys.argv[1], sys.argv[2:]
runs = [(f"intacta-{i + 1}", p) for i, p in enumerate(intactas)]
exps = sorted(glob.glob(f"results/{suite}/2*-E*"), key=lambda p: [int(x) for x in re.search(r"E([0-9.]+)$", p).group(1).split(".")])
runs += [(re.search(r"(E[0-9.]+)$", p).group(1), p.replace(os.sep, "/")) for p in exps]
VERD = {"PASS", "FAIL", "ERROR", "SKIP"}
data, order = {}, []
for name, p in runs:
    for line in open(p + "/veredictos.txt", encoding="utf-8"):
        toks = line.split()
        if not toks:
            continue
        i = 0 if toks[0] in VERD else 1
        verdict, rest = toks[i], line.split(None, i + 1)[i + 1]
        q = re.match(r'S2 proveedor "([^"]+)"', rest)
        tid = q.group(1) if q else rest.split(" ")[0]
        m = re.search(r'\["([a-z_]+)"\]', rest)
        if m:
            tid += "[" + m.group(1) + "]"
        if tid not in order:
            order.append(tid)
        data[(tid, name)] = verdict
names = [n for n, _ in runs]
print("Veredicto de cada test (fila) en cada corrida (columna). Fuente: <carpeta>/veredictos.txt")
for n, p in runs:
    print(f"  {n:10} {p}")
print()
w = max(len(t) for t in order) + 2
print(f"{'test':{w}}" + "".join(f"{n:>10}" for n in names))
for t in order:
    print(f"{t:{w}}" + "".join(f"{data.get((t, n), '-'):>10}" for n in names))
