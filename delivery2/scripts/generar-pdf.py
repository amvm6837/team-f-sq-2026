"""REQ-13 · Genera delivery2/team-F-p2.pdf a partir de delivery2/evidence/team-F-p2-es.md (fuente única).

Uso (desde la raíz del repo):
    python -I delivery2/scripts/documento.py      # 1) rellena tablas y cruza IDs con el runner
    python -I delivery2/scripts/generar-pdf.py    # 2) Markdown -> HTML (python-markdown) -> PDF (Chrome/Edge headless)

Requiere: python-markdown (pip install markdown) y Google Chrome o Microsoft Edge instalados.
"""
import os
import shutil
import subprocess
import sys

import markdown

D2 = os.path.normpath(os.path.join(os.path.dirname(__file__), ".."))
SRC = os.path.join(D2, "evidence", "team-F-p2-es.md")
HTML = os.path.join(D2, "evidence", "team-F-p2.html")   # junto al .md: las rutas relativas de las imágenes funcionan
PDF = os.path.join(D2, "team-F-p2.pdf")

CSS = """
@page { size: A4; margin: 14mm 12mm 14mm 12mm; }
body { font-family: "Segoe UI", Arial, sans-serif; font-size: 9.2pt; line-height: 1.35; color: #111; }
h1 { font-size: 17pt; margin: 0 0 4pt 0; }
h2 { font-size: 13pt; margin: 14pt 0 5pt; border-bottom: 1px solid #999; padding-bottom: 2pt; break-after: avoid; }
h3 { font-size: 10.5pt; margin: 10pt 0 4pt; break-after: avoid; }
p, li { orphans: 3; widows: 3; }
table { border-collapse: collapse; width: 100%; margin: 4pt 0 8pt; font-size: 7.4pt; table-layout: auto; }
thead { display: table-header-group; }
tr { break-inside: avoid; page-break-inside: avoid; }
th { background: #e8ecf1; text-align: left; }
th, td { border: 1px solid #b5b5b5; padding: 2.2pt 3pt; vertical-align: top; overflow-wrap: break-word; word-break: normal; hyphens: manual; }
code { font-family: Consolas, "Courier New", monospace; font-size: 0.92em; background: #f3f3f3; padding: 0 1.5pt; overflow-wrap: anywhere; }
pre { background: #f6f6f6; border: 1px solid #ddd; padding: 5pt; font-size: 7.4pt; white-space: pre-wrap; overflow-wrap: anywhere; break-inside: avoid; }
pre code { background: none; padding: 0; }
hr { border: 0; border-top: 1px solid #ccc; margin: 10pt 0; }
a { color: #0b4f9c; text-decoration: none; }
img { max-width: 100%; }
p img { vertical-align: top; border: 1px solid #ccc; }
"""


def chrome():
    for p in (r"C:\Program Files\Google\Chrome\Application\chrome.exe",
              r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe",
              shutil.which("google-chrome") or "", shutil.which("chromium") or ""):
        if p and os.path.exists(p):
            return p
    sys.exit("No se encontró Chrome ni Edge para imprimir el PDF")


md = open(SRC, encoding="utf-8").read()


def listas_con_linea_en_blanco(texto):
    """python-markdown exige una línea en blanco antes de una lista que sigue a un párrafo."""
    out, prev = [], ""
    es_item = lambda l: l.lstrip().startswith(("- ", "* ")) or bool(__import__("re").match(r"\s*\d+\. ", l))
    for linea in texto.split("\n"):
        if es_item(linea) and prev.strip() and not es_item(prev) and not prev.lstrip().startswith(("|", "```")) and not prev.startswith("  "):
            out.append("")
        out.append(linea)
        prev = linea
    return "\n".join(out)


md = listas_con_linea_en_blanco(md)
body = markdown.markdown(md, extensions=["tables", "fenced_code", "sane_lists"])
body = body.replace("\|", "|")   # python-markdown deja la barra escapada de las celdas dentro de <code>
html = f'<!doctype html><html lang="es"><head><meta charset="utf-8"><title>team-F-p2</title><style>{CSS}</style></head><body>{body}</body></html>'
open(HTML, "w", encoding="utf-8").write(html)
r = subprocess.run([chrome(), "--headless=new", "--disable-gpu", "--no-pdf-header-footer",
                    f"--print-to-pdf={PDF}", "file:///" + HTML.replace("\\", "/")],
                   capture_output=True, text=True, timeout=180)
if not os.path.exists(PDF):
    sys.exit(f"Chrome no generó el PDF: {r.stderr[-800:]}")
if not os.environ.get("CONSERVAR_HTML"):
    os.remove(HTML)
print(f"PDF generado: {PDF} ({os.path.getsize(PDF) // 1024} KiB)")
