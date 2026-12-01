"""Aplica un "parche" de reemplazo exacto a un archivo (REQ-08).

Uso: python -I aplicar-parche.py <archivo-objetivo> <parche.py>

<parche.py> define REEMPLAZOS = [("texto original", "texto nuevo"), ...]. Los textos se escriben con "\n" y se
adaptan a CRLF si el archivo usa CRLF (la copia de Keycloak está en Windows con core.autocrlf=true). Cada texto
original debe aparecer EXACTAMENTE una vez; si no, no se toca el archivo y se sale con código 2.
Se usa este formato y no `git apply` porque los diffs unificados fallan con los finales de línea mixtos.
"""
import runpy
import sys

target, patch = sys.argv[1], sys.argv[2]
pairs = runpy.run_path(patch)["REEMPLAZOS"]
src = open(target, encoding="utf-8", newline="").read()
crlf = "\r\n" in src


def norm(s):
    s = s.replace("\r\n", "\n")
    return s.replace("\n", "\r\n") if crlf else s


out = src
for old, new in pairs:
    old, new = norm(old), norm(new)
    n = out.count(old)
    if n != 1:
        sys.exit(f"ABORTA: el texto original aparece {n} veces (se exige 1): {old!r}")
    out = out.replace(old, new)
open(target, "w", encoding="utf-8", newline="").write(out)
print(f"parche aplicado: {len(pairs)} reemplazo(s) en {target}")
