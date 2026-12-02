"""Cobertura de interacción de una corrida del runner (REQ-12, PDF §3.5). Todo sale de evidencia de la corrida:

    python scripts/cobertura.py results/<yyyyMMdd-HHmmss>        # escribe <corrida>/cobertura.md

K2  denominador = operaciones de keycloak-admin-client (js/libs/keycloak-admin-client/src/resources/organizations.ts);
    numerador   = peticiones del access log HTTP de Keycloak (keycloak-*.log de cada suite), por método + plantilla + código.
K1  filas insertadas/actualizadas/borradas por tabla (k1-estadisticas-*.tsv: pg_stat_user_tables al cerrar cada entorno).
K3  correos por tipo de plantilla (k3-mensajes.tsv: registro del buzón antes de vaciarlo y al cerrar).
K4  endpoints del IdP por canal (idp-*.log, access log del IdP): back-channel = desde la IP de Toxiproxy (arnes.txt);
    front-channel = desde la puerta de enlace de la red (el navegador entra por el puerto mapeado).
Flujos y matriz conector × aspecto: tabla de diseño (evidence/diseno-casos-REQ-04.md) + veredictos (resumen.txt).
"""
import collections
import glob
import os
import re
import sys

run = sys.argv[1].rstrip("/\\")
root = os.path.dirname(os.path.abspath(__file__))
d2 = os.path.dirname(root)
ORG_TS = os.path.join(d2, "..", "keycloak", "js", "libs", "keycloak-admin-client", "src", "resources", "organizations.ts")
DESIGN = os.path.join(d2, "evidence", "diseno-casos-REQ-04.md")
out = []
w = out.append


def read(p):
    with open(p, encoding="utf-8", errors="replace") as f:
        return f.read()


# --------------------------------------------------------------------------- veredictos de la corrida
verdict = {}
for line in read(os.path.join(run, "resumen.txt")).splitlines():
    m = re.match(r"^(PASS|FAIL|ERROR) (\S+)", line)
    if m:
        base = re.sub(r"\[.*\]$", "", m.group(2))
        prev = verdict.get(base)
        rank = {"PASS": 0, "FAIL": 1, "ERROR": 2}
        if prev is None or rank[m.group(1)] > rank[prev]:
            verdict[base] = m.group(1)
mark = {"PASS": "✓", "FAIL": "✗", "ERROR": "!"}

w(f"# Cobertura de interacción — corrida `{os.path.basename(run)}`")
w("")
w("Generado por `scripts/cobertura.py` a partir de la evidencia de la corrida (no a mano). ✓ = PASS, ✗ = FAIL (hallazgo), ! = ERROR.")
w("")

# --------------------------------------------------------------------------- K2
ts = read(ORG_TS)
base_path = re.search(r'path:\s*"(/admin/realms/\{realm\}/organizations)"', ts).group(1)
ops = []
for m in re.finditer(r"public (\w+) = this\.make(Update)?Request<[\s\S]*?>\(\s*\{([\s\S]*?)\}\s*,?\s*\)\s*;", ts):
    name, body = m.group(1), m.group(3)
    method = re.search(r'method:\s*"(\w+)"', body).group(1)
    pm = re.search(r'path:\s*"([^"]*)"', body)
    path = pm.group(1) if pm else "/"
    tmpl = (base_path + ("" if path == "/" else path))
    ops.append((name, method, tmpl))
literal = lambda t: len(re.sub(r"\{[^}]+\}", "", t))
matchers = sorted(((n, m, t, re.compile("^" + re.sub(r"\\\{[^}]+\\\}", "[^/]+", re.escape(t)) + "/?$")) for n, m, t in ops),
                  key=lambda x: -literal(x[2]))
seen = collections.defaultdict(collections.Counter)
unmatched = collections.Counter()
acc = re.compile(r'"(GET|POST|PUT|DELETE|PATCH) (/admin/realms/[^ ?"]+)(?:\?[^ "]*)? HTTP/[\d.]+" (\d{3})')
logs = [p for p in glob.glob(os.path.join(run, "*", "keycloak-*.log"))]
for p in logs:
    for line in read(p).splitlines():
        if "access-log" not in line:
            continue
        a = acc.search(line)
        if not a or ("/organizations" not in a.group(2) and "/orgs/" not in a.group(2)):
            continue
        meth, path, code = a.groups()
        for n, m, t, rx in matchers:
            if m == meth and rx.match(path):
                seen[n][code] += 1
                break
        else:
            unmatched[(meth, re.sub(r"/[0-9a-f-]{36}", "/{id}", re.sub(r"^/admin/realms/[^/]+", "/admin/realms/{realm}", path)), code)] += 1
covered = [o for o in ops if seen[o[0]]]
w("## K2 — operaciones de `keycloak-admin-client` (organizations.ts) observadas en el access log de Keycloak")
w("")
w(f"**{len(covered)} de {len(ops)} operaciones ejercitadas** (logs: {', '.join(sorted(os.path.relpath(p, run) for p in logs))}).")
w("")
w("| Operación del cliente | Método | Ruta | Peticiones | Códigos observados |")
w("|---|---|---|---|---|")
for n, m, t in ops:
    c = seen[n]
    codes = ", ".join(f"{k}×{v}" for k, v in sorted(c.items())) if c else "**no ejercitada**"
    w(f"| `{n}` | {m} | `{t.replace(base_path, '…/organizations')}` | {sum(c.values())} | {codes} |")
w("")
if unmatched:
    w("Peticiones a rutas de organizaciones que **no** corresponden a ninguna operación del cliente:")
    w("")
    for (m, p, c), k in sorted(unmatched.items()):
        w(f"- `{m} {p}` → {c} ×{k}")
    w("")

# --------------------------------------------------------------------------- K1
w("## K1 — filas por tabla según PostgreSQL (`pg_stat_user_tables` al cerrar cada entorno)")
w("")
w("Cada suite crea su propia BD; los números incluyen la migración de Liquibase y el usuario admin de arranque (p. ej. `realm`, `user_entity`).")
w("")
k1 = collections.OrderedDict()
tables = ["org", "org_domain", "org_invitation", "user_group_membership", "keycloak_group", "user_entity", "federated_identity", "redirect_uris", "realm"]
for p in sorted(glob.glob(os.path.join(run, "*", "k1-estadisticas-*.tsv"))):
    key = os.path.relpath(p, run).replace("\\", "/")
    rows = {}
    for line in read(p).splitlines():
        parts = line.split("\t")
        if len(parts) == 4 and parts[0] in tables:
            rows[parts[0]] = tuple(int(x) for x in parts[1:])
    k1[key] = rows
w("| Entorno | " + " | ".join(tables) + " |")
w("|---|" + "---|" * len(tables))
for key, rows in k1.items():
    w(f"| `{key}` | " + " | ".join("{}/{}/{}".format(*rows[t]) if t in rows else "—" for t in tables) + " |")
w("")
w("Formato de cada celda: insert/update/delete. Una tabla con 0/0/0 en todos los entornos no fue tocada por ninguna prueba.")
untouched = [t for t in tables if all(sum(r.get(t, (0, 0, 0))) == 0 for r in k1.values())]
w("")
w(f"Tablas de la interfaz de K1 sin escrituras en toda la corrida: {', '.join(untouched) if untouched else 'ninguna'}.")
w("")

# --------------------------------------------------------------------------- K3
w("## K3 — correos recibidos por tipo de plantilla (buzón de Mailpit)")
w("")
k3 = collections.defaultdict(collections.Counter)
for p in sorted(glob.glob(os.path.join(run, "*", "k3-mensajes.tsv"))):
    suite = os.path.basename(os.path.dirname(p))
    for line in read(p).splitlines():
        parts = line.split("\t")
        if len(parts) >= 2:
            k3[suite][parts[1]] += 1
kinds = ["invitacion-registro", "invitacion-usuario-existente", "verificacion-email", "invitacion-otro", "otro"]
w("| Suite | " + " | ".join(kinds) + " |")
w("|---|" + "---|" * len(kinds))
for suite, c in sorted(k3.items()):
    w(f"| {suite} | " + " | ".join(str(c.get(k, 0)) for k in kinds) + " |")
w("")

# --------------------------------------------------------------------------- K4
w("## K4 — endpoints del IdP por canal (access log del contenedor `idp`)")
w("")
k4 = collections.Counter()
for p in sorted(glob.glob(os.path.join(run, "*", "idp-*.log"))):
    suite_dir = os.path.dirname(p)
    m = re.search(r"toxiproxy_ip=(\S+)", read(os.path.join(suite_dir, "arnes.txt"))) if os.path.exists(os.path.join(suite_dir, "arnes.txt")) else None
    toxi = m.group(1) if m else None
    for line in read(p).splitlines():
        if "access-log" not in line:
            continue
        a = re.search(r"\) (\S+) - .*?\"(GET|POST) (/[^ ?\"]*)", line)
        if not a:
            continue
        ip, meth, path = a.groups()
        if path.startswith("/resources/") or path.startswith("/admin/") or "/realms/master/" in path:
            continue  # recursos estáticos y llamadas de administración del arnés
        ep = re.sub(r"^/realms/[^/]+", "/realms/{realm}", path)
        ch = "back-channel (Keycloak → Toxiproxy → IdP)" if ip == toxi else "front-channel (navegador, puerto mapeado)" if ip.endswith(".1") else f"otro ({ip})"
        k4[(os.path.basename(suite_dir), ch, f"{meth} {ep}")] += 1
w("| Suite | Canal | Endpoint | Peticiones |")
w("|---|---|---|---|")
for (s, ch, ep), n in sorted(k4.items()):
    w(f"| {s} | {ch} | `{ep}` | {n} |")
w("")

# --------------------------------------------------------------------------- flujos
w("## Flujos — identificados en REQ-02 / `CLAUDE.md` vs. ejecutados")
w("")
flows = [
    ("Invitar a un usuario nuevo → correo → registro → miembro (principal)", "B1"),
    ("Broker con email de dominio ajeno → rechazo → sin membresía (error)", "B2"),
    ("Enlace de invitación revocada (error alterno)", "B3"),
    ("Falla de SMTP durante la invitación", "B4"),
    ("Falla de PostgreSQL al aceptar", "B5"),
    ("Invitar a un usuario existente → confirma por action token → miembro (M3b solo abre la página de confirmación)", None),
    ("Invitación vencida (expiración) → enlace inválido", None),
    ("Broker con membresía MANAGED (cuenta federada desde la organización)", None),
]
w("| Flujo | Test | Veredicto |")
w("|---|---|---|")
for f, t in flows:
    w(f"| {f} | {t or '—'} | {verdict.get(t, 'no ejecutado') if t else '**no cubierto**'} |")
w("")

# --------------------------------------------------------------------------- matriz conector × aspecto
ASPECTS = [("conectividad", r"conectividad"), ("interfaz", r"interfaz|negativo"), ("datos / límite", r"datos|l[ií]mite"),
           ("error", r"error|negativo"), ("tiempo", r"tiempo|concurrencia"), ("falla", r"falla"), ("contrato", r"contrato"),
           ("flujo", r"negocio")]
cells = collections.defaultdict(list)
for line in read(DESIGN).splitlines():
    m = re.match(r"^\| ((?:[DMIABC]\d+)|C-T) \| ([^|]*)\| ([^|]*)\| ([^|]*)\| ([^|]*)\|", line)
    if not m:
        continue
    cid, sub, conn, aspect, tech = (x.strip() for x in m.groups())
    text = (aspect + " " + tech).lower()
    for k in sorted(set(re.findall(r"K\d", conn))):
        for an, rx in ASPECTS:
            if re.search(rx, text):
                cells[(k, an)].append(cid)
w("## Matriz conector × aspecto (tabla de diseño + veredictos de esta corrida)")
w("")
w("| Conector | " + " | ".join(a for a, _ in ASPECTS) + " |")
w("|---|" + "---|" * len(ASPECTS))
gaps = []
for k in ["K1", "K2", "K3", "K4", "K5"]:
    row = []
    for an, _ in ASPECTS:
        ids = cells.get((k, an), [])
        if ids:
            row.append(" ".join(f"{i}{mark.get(verdict.get(i, ''), '?')}" for i in ids))
        else:
            row.append("—")
            gaps.append(f"{k} × {an}")
    w(f"| {k} | " + " | ".join(row) + " |")
w("")
w("Celdas vacías (a explicar en el análisis): " + ", ".join(gaps) + ".")
w("")

dest = os.path.join(run, "cobertura.md")
with open(dest, "w", encoding="utf-8") as f:
    f.write("\n".join(out) + "\n")
print(dest)
