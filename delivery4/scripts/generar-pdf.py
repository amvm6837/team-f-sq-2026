"""REQ-05 · Genera delivery4/team-F-p4.pdf a partir de delivery4/evidence/team-F-p4-es.md (fuente única).

Copia del script de la Entrega 3 (mismo formato); las fuentes y el escudo se leen, sin cambiarlos, de `delivery3/assets/`.

Formato: el de la entrega 2 (`docs/[REFERENCIA] team-F-p2.docx.pdf`):
- portada con título, integrantes, profesores y escudo de la UNAL, en Ancizar Sans;
- cuerpo en Quattrocento Sans, encabezados numerados ("1.  Título"), tablas con cabecera gris y código en Consolas.
Las fuentes (licencia OFL, Google Fonts) y el escudo están en `delivery3/assets/` y se incrustan en el HTML.
Los nombres de la portada salen de la línea "Integrantes:" del §1 del documento.

Uso (desde la raíz del repo):
    python -I delivery4/scripts/generar-pdf.py    # Markdown -> HTML (python-markdown) -> PDF (Chrome/Edge headless)

Requiere: python-markdown (pip install markdown) y Google Chrome o Microsoft Edge instalados.
"""
import base64
import html as html_lib
import os
import re
import shutil
import subprocess
import sys

import markdown

D4 = os.path.normpath(os.path.join(os.path.dirname(__file__), ".."))
SRC = os.path.join(D4, "evidence", "team-F-p4-es.md")
HTML = os.path.join(D4, "evidence", "team-F-p4.html")   # junto al .md: las rutas relativas de las imágenes funcionan
PDF = os.path.join(D4, "team-F-p4.pdf")
ASSETS = os.path.join(D4, "..", "delivery3", "assets")

TITULO = "Entrega 4: Informe Técnico"
PROFESORES = ["Jeisson Andrés Vergara Vargas", "Camilo Ernesto Vargas Romero"]
PIE = ["Universidad Nacional de Colombia", "Sede Bogotá",
       "Departamento de Ingeniería de Sistemas e Industrial", "2026-II"]


def b64(ruta):
    return base64.b64encode(open(os.path.join(ASSETS, ruta), "rb").read()).decode()


def font_face(familia, archivo, peso="normal", estilo="normal"):
    return (f'@font-face {{ font-family: "{familia}"; font-weight: {peso}; font-style: {estilo}; '
            f'src: url(data:font/ttf;base64,{b64("fonts/" + archivo)}) format("truetype"); }}\n')


FONTS = (font_face("Quattrocento Sans", "QuattrocentoSans-Regular.ttf")
         + font_face("Quattrocento Sans", "QuattrocentoSans-Bold.ttf", "bold")
         + font_face("Quattrocento Sans", "QuattrocentoSans-Italic.ttf", "normal", "italic")
         + font_face("Quattrocento Sans", "QuattrocentoSans-BoldItalic.ttf", "bold", "italic")
         + font_face("Ancizar Sans", "AncizarSans-wght.ttf", "100 900"))

CSS = FONTS + """
@page { size: A4; margin: 18mm 14mm 16mm 14mm; }
body { font-family: "Quattrocento Sans", "Segoe UI", Arial, sans-serif; font-size: 9.6pt; line-height: 1.35; color: #111; }
p { text-align: justify; margin: 0 0 6pt; }
p, li { orphans: 3; widows: 3; }
li { margin: 1pt 0; }
h1 { display: none; }
h2 { font-size: 11pt; font-weight: normal; margin: 14pt 0 7pt; break-after: avoid; }
h3 { font-size: 10pt; font-weight: normal; margin: 10pt 0 5pt; break-after: avoid; }
h2 .num, h3 .num { font-weight: bold; display: inline-block; min-width: 26pt; }
h3 .num { font-weight: normal; }
table { border-collapse: collapse; width: 100%; margin: 4pt 0 9pt; font-size: 8pt; table-layout: auto; }
thead { display: table-header-group; }
tr { break-inside: avoid; page-break-inside: avoid; }
th { background: #e8ecf1; text-align: left; font-weight: bold; }
th, td { border: 1px solid #b5b5b5; padding: 2.4pt 3.5pt; vertical-align: top; overflow-wrap: break-word; word-break: normal; hyphens: manual; }
code { font-family: Consolas, "Courier New", monospace; font-size: 0.92em; background: #f1f1f1; padding: 0 2pt; overflow-wrap: anywhere; }
pre { background: #f6f6f6; border: 1px solid #ddd; padding: 5pt; font-size: 7.4pt; white-space: pre-wrap; overflow-wrap: anywhere; break-inside: avoid; }
pre code { background: none; padding: 0; }
hr { border: 0; border-top: 1px solid #8a8a8a; margin: 12pt 0; }
a { color: #1155cc; text-decoration: none; }
img { max-width: 100%; }
p img { vertical-align: top; border: 1px solid #ccc; }
.anexo { break-before: page; }
td.id { white-space: nowrap; }

/* Portada, como la de la entrega 2 */
.portada { font-family: "Ancizar Sans", "Quattrocento Sans", sans-serif; font-size: 10.5pt; text-align: center;
           height: 259mm; display: flex; flex-direction: column; break-after: page; line-height: 1.45; }
.portada p { text-align: center; margin: 0; }
.portada .titulo { margin-top: 2mm; }
.portada .autores { margin-top: 30mm; }
.portada .profesores { margin-top: 30mm; }
.portada .pie { margin-top: auto; }
.portada img { width: 25mm; border: 0; margin-bottom: 3mm; }
"""


def chrome():
    for p in (r"C:\Program Files\Google\Chrome\Application\chrome.exe",
              r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe",
              shutil.which("google-chrome") or "", shutil.which("chromium") or ""):
        if p and os.path.exists(p):
            return p
    sys.exit("No se encontró Chrome ni Edge para imprimir el PDF")


def listas_con_linea_en_blanco(texto):
    """python-markdown exige una línea en blanco antes de una lista que sigue a un párrafo."""
    out, prev = [], ""
    es_item = lambda l: l.lstrip().startswith(("- ", "* ")) or bool(re.match(r"\s*\d+\. ", l))
    for linea in texto.split("\n"):
        if es_item(linea) and prev.strip() and not es_item(prev) and not prev.lstrip().startswith(("|", "```")) and not prev.startswith("  "):
            out.append("")
        out.append(linea)
        prev = linea
    return "\n".join(out)


def integrantes(texto):
    m = re.search(r"^Integrantes:\s*\**(.+?)\**\s*$", texto, re.M)
    if not m or "COMPLETAR" in m.group(1):
        sys.exit("Faltan los nombres de los integrantes en el §1 (línea 'Integrantes:')")
    return [n.strip() for n in m.group(1).split(",") if n.strip()]


def portada(nombres):
    e = html_lib.escape
    lineas = lambda xs: "".join(f"<p>{e(x)}</p>" for x in xs)
    return (f'<section class="portada"><p class="titulo">{e(TITULO)}</p>'
            f'<div class="autores"><p>Presentado por:</p><p>Grupo F</p>{lineas(nombres)}</div>'
            f'<div class="profesores"><p>Profesores:</p>{lineas(PROFESORES)}</div>'
            f'<div class="pie"><img src="data:image/png;base64,{b64("escudo-unal.png")}" alt="Escudo UNAL">'
            f'{lineas(PIE)}</div></section>')


def numerar_encabezados(body):
    """'<h2>1. Equipo</h2>' -> número en negrita separado del título, como en la referencia."""
    def rep(m):
        tag, num, resto = m.group(1), m.group(2), m.group(3)
        return f'<{tag}><span class="num">{num}</span>{resto}</{tag}>'
    body = re.sub(r"<(h[23])>((?:\d+\.)+\d*\.?|A\.\d+)\s+(.*?)</\1>", rep, body)
    body = body.replace("<h2>Anexo", '<h2 class="anexo">Anexo', 1)   # solo el primer anexo abre página
    # IDs cortos (FR-01, T24b, PR-5…) en una sola línea, aunque la columna sea angosta
    return re.sub(r"<td>((?:<strong>)?[A-Z][\w.\-]{0,5}(?:</strong>)?)</td>", r'<td class="id">\1</td>', body)


md = open(SRC, encoding="utf-8").read()
nombres = integrantes(md)
body = markdown.markdown(listas_con_linea_en_blanco(md), extensions=["tables", "fenced_code", "sane_lists"])
body = body.replace("\\|", "|")   # python-markdown deja la barra escapada de las celdas dentro de <code>
body = numerar_encabezados(body)
html = (f'<!doctype html><html lang="es"><head><meta charset="utf-8"><title>team-F-p4</title>'
        f'<style>{CSS}</style></head><body>{portada(nombres)}{body}</body></html>')
open(HTML, "w", encoding="utf-8").write(html)
r = subprocess.run([chrome(), "--headless=new", "--disable-gpu", "--no-pdf-header-footer",
                    f"--print-to-pdf={PDF}", "file:///" + HTML.replace("\\", "/")],
                   capture_output=True, text=True, timeout=180)
if not os.path.exists(PDF):
    sys.exit(f"Chrome no generó el PDF: {r.stderr[-800:]}")
if not os.environ.get("CONSERVAR_HTML"):
    os.remove(HTML)
print(f"PDF generado: {PDF} ({os.path.getsize(PDF) // 1024} KiB)")
