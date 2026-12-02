"""Copias mutadas del contrato K2 para los experimentos de REQ-09 (no tocan el contrato real).

    python scripts/s2-mutar-contrato.py E2.1 results/s2-experimentos/contrato-E2.1.json
    python scripts/s2-mutar-contrato.py E2.2 results/s2-experimentos/contrato-E2.2.json

E2.1  Renombrar un campo en la respuesta esperada: alias → slug (cuerpos y reglas). Simula que el
      equipo consumidor cambió lo que espera sin que el proveedor cambie.
E2.2  Contrato más fuerte que el proveedor: en C4 se exige que el dominio esté verificado
      ($.domains[0].verified = true). Se eligió tras observar respuestas reales (verified=false).
E2.4  (X2 de REQ-12) Cambiar un formato: "domains" pasa de lista de objetos {name, verified} a lista de
      strings ["acme.test"], en peticiones y respuestas, y las reglas $…domains[0].name pasan a $…domains[0].
"""
import json
import sys
from pathlib import Path

exp, out = sys.argv[1], Path(sys.argv[2])
src = Path(__file__).resolve().parents[1] / "contracts" / "organizations-api.json"
c = json.loads(src.read_text(encoding="utf-8"))


def domains_as_strings(node):
    if isinstance(node, dict):
        out = {}
        for k, v in node.items():
            if k == "domains" and isinstance(v, list):
                out[k] = [d["name"] if isinstance(d, dict) else d for d in v]
            else:
                out[k] = domains_as_strings(v)
        return out
    if isinstance(node, list):
        return [domains_as_strings(x) for x in node]
    return node


def rename(node, old, new):
    if isinstance(node, dict):
        return {(new if k == old else k): rename(v, old, new) for k, v in node.items()}
    if isinstance(node, list):
        return [rename(x, old, new) for x in node]
    return node


changed = []
for it in c["interactions"]:
    if exp == "E2.1":
        body = it.get("response", {}).get("body")
        if body is not None and "alias" in json.dumps(body):
            it["response"]["body"] = rename(body, "alias", "slug")
            it["rules"] = {k.replace(".alias", ".slug"): v for k, v in it.get("rules", {}).items()}
            changed.append(it["id"])
    elif exp == "E2.4":
        before = json.dumps(it, ensure_ascii=False)
        for part in ("request", "response"):
            if "body" in it.get(part, {}):
                it[part]["body"] = domains_as_strings(it[part]["body"])
        if "rules" in it:
            it["rules"] = {k.replace("domains[0].name", "domains[0]"): v for k, v in it["rules"].items()}
        if json.dumps(it, ensure_ascii=False) != before:
            changed.append(it["id"])
    elif exp == "E2.2" and it["id"] == "C4":
        it.setdefault("rules", {})["$.domains[0].verified"] = "^true$"
        changed.append(it["id"])
if not changed:
    sys.exit(f"experimento {exp} no cambió nada")
c["experiment"] = {"id": exp, "interacciones_cambiadas": changed}
out.parent.mkdir(parents=True, exist_ok=True)
out.write_text(json.dumps(c, ensure_ascii=False, indent=2), encoding="utf-8")
print(f"{exp}: {out} (interacciones cambiadas: {', '.join(changed)})")
