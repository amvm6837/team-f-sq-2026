"""Genera delivery3/team-F-p3-presentacion.pptx: la presentación de la Entrega 3.

El contenido es el de `evidence/team-F-p3-deck.md`: si cambia uno, hay que cambiar el otro.
El estilo es el de la presentación de la Entrega 2 (`docs/[REFERENCIA] Entrega-2-Team-F.pptx`):
- 16:9, portada oscura;
- etiqueta en IBM Plex Mono azul y titular en Space Grotesk;
- tarjetas blancas con borde gris y *tag* rojo;
- recuadro inferior celeste.
Las fuentes (OFL) están en `delivery3/assets/fonts/`; si no están instaladas, PowerPoint las sustituye.

Uso (desde la raíz del repo):
    python -I delivery3/scripts/generar-pptx.py     # requiere python-pptx (pip install python-pptx)
"""
import os
import re

from pptx import Presentation
from pptx.dml.color import RGBColor
from pptx.enum.dml import MSO_LINE
from pptx.enum.shapes import MSO_CONNECTOR, MSO_SHAPE
from pptx.enum.text import MSO_ANCHOR, PP_ALIGN
from pptx.oxml.ns import qn
from pptx.util import Inches, Pt

D3 = os.path.normpath(os.path.join(os.path.dirname(__file__), ".."))
OUT = os.environ.get("PPTX_OUT") or os.path.join(D3, "team-F-p3-presentacion.pptx")

SANS, MONO = "Space Grotesk", "IBM Plex Mono"
C = {k: RGBColor.from_string(v) for k, v in dict(
    dark="0F172A", ink="1E293B", body="334155", muted="64748B", sky="0284C7", sky2="38BDF8",
    red="E11D48", line="E2E8F0", card="FFFFFF", bg="F8FAFC", callout="E0F2FE", white="F8FAFC",
    cover_sub="CBD5E1", cover_names="F1F5F9", head="F1F5F9", green="15803D").items()}

prs = Presentation()
prs.slide_width, prs.slide_height = Inches(13.333), Inches(7.5)
BLANK = prs.slide_layouts[6]


# ---------- utilidades ----------
def runs(par, text, size, color, font=SANS, bold=False):
    """Texto con **negrita** y `código` (en mono) dentro de un párrafo."""
    for tok in re.split(r"(\*\*.+?\*\*|`.+?`|\*[^*\s][^*]*?\*)", text):
        if not tok:
            continue
        r = par.add_run()
        if tok.startswith("**"):
            r.text, b, f = tok[2:-2], True, font
        elif tok.startswith("*") and len(tok) > 2:
            r.text, b, f = tok[1:-1], bold, font
            r.font.italic = True
        elif tok.startswith("`"):
            r.text, b, f = tok[1:-1], bold, MONO
        else:
            r.text, b, f = tok, bold, font
        r.font.name, r.font.size, r.font.bold, r.font.color.rgb = f, Pt(size), b, color


def text(slide, x, y, w, h, lines, size=14, color=C["ink"], font=SANS, bold=False,
         align=PP_ALIGN.LEFT, anchor=MSO_ANCHOR.TOP, space=4):
    tb = slide.shapes.add_textbox(Inches(x), Inches(y), Inches(w), Inches(h))
    tf = tb.text_frame
    tf.word_wrap = True
    tf.vertical_anchor = anchor
    for m in ("margin_left", "margin_right", "margin_top", "margin_bottom"):
        setattr(tf, m, 0)
    for i, ln in enumerate([lines] if isinstance(lines, str) else lines):
        p = tf.paragraphs[0] if i == 0 else tf.add_paragraph()
        p.alignment = align
        p.space_after = Pt(space)
        runs(p, ln, size, color, font, bold)
    return tb


def box(slide, x, y, w, h, fill, line=None, rounded=True, radius=0.06):
    shp = slide.shapes.add_shape(MSO_SHAPE.ROUNDED_RECTANGLE if rounded else MSO_SHAPE.RECTANGLE,
                                 Inches(x), Inches(y), Inches(w), Inches(h))
    if rounded:
        shp.adjustments[0] = radius
    shp.fill.solid()
    shp.fill.fore_color.rgb = fill
    if line is None:
        shp.line.fill.background()
    else:
        shp.line.color.rgb = line
        shp.line.width = Pt(0.75)
    shp.shadow.inherit = False
    return shp


def base(kicker, title, bg=C["bg"]):
    s = prs.slides.add_slide(BLANK)
    s.background.fill.solid()
    s.background.fill.fore_color.rgb = bg
    text(s, 0.7, 0.45, 12, 0.3, kicker, 10.5, C["sky"], MONO)
    text(s, 0.7, 0.75, 12, 0.6, title, 25.5, C["dark"])
    return s


def card(s, x, y, w, h, title, tag, body, body_size=13, title_size=15):
    box(s, x, y, w, h, C["card"], C["line"])
    text(s, x + 0.22, y + 0.18, w - 0.44, 0.35, title, title_size, C["dark"], bold=True)
    text(s, x + 0.22, y + 0.55, w - 0.44, 0.25, tag, 10, C["red"], MONO)
    text(s, x + 0.22, y + 0.88, w - 0.44, h - 1.0, body, body_size, C["body"], space=3)


def callout(s, y, h, msg, size=14):
    box(s, 0.7, y, 11.93, h, C["callout"])
    box(s, 0.7, y, 0.08, h, C["sky"], rounded=False)
    text(s, 1.0, y, 11.4, h, msg, size, C["dark"], anchor=MSO_ANCHOR.MIDDLE)


def table(s, x, y, w, col_w, rows, size=12, row_h=0.42, head_size=11, id_col=True):
    gf = s.shapes.add_table(len(rows), len(col_w), Inches(x), Inches(y), Inches(w), Inches(row_h * len(rows)))
    tbl = gf.table
    tblPr = tbl._tbl.tblPr
    style = tblPr.find(qn("a:tableStyleId"))
    if style is None:
        style = tblPr.makeelement(qn("a:tableStyleId"), {})
        tblPr.append(style)
    style.text = "{2D5ABB26-0587-4C30-8999-92F81FD0307C}"   # "No Style, No Grid"
    for i, cw in enumerate(col_w):
        tbl.columns[i].width = Inches(cw)
    for r, row in enumerate(rows):
        tbl.rows[r].height = Inches(row_h)
        for c, val in enumerate(row):
            cell = tbl.cell(r, c)
            cell.fill.solid()
            cell.fill.fore_color.rgb = C["head"] if r == 0 else C["card"]
            cell.margin_left = cell.margin_right = Inches(0.1)
            cell.margin_top = cell.margin_bottom = Inches(0.05)
            cell.vertical_anchor = MSO_ANCHOR.MIDDLE
            tf = cell.text_frame
            tf.word_wrap = True
            p = tf.paragraphs[0]
            if r == 0:
                runs(p, val, head_size, C["sky"], MONO)
            else:
                es_id = id_col and c == 0
                runs(p, val, size, C["red"] if es_id else C["ink"], MONO if es_id else SANS)
            # línea inferior gris en cada celda
            tcPr = cell._tc.get_or_add_tcPr()
            ln = tcPr.makeelement(qn("a:lnB"), {"w": "9525"})
            sf = ln.makeelement(qn("a:solidFill"), {})
            clr = sf.makeelement(qn("a:srgbClr"), {"val": "E2E8F0"})
            sf.append(clr)
            ln.append(sf)
            tcPr.append(ln)
    return gf


def notes(s, txt):
    s.notes_slide.notes_text_frame.text = txt


# ---------- portada ----------
s = prs.slides.add_slide(BLANK)
s.background.fill.solid()
s.background.fill.fore_color.rgb = C["dark"]
text(s, 0.8, 0.9, 11.5, 1.3, "Entrega 3: Verificación funcional a nivel de sistema", 37.5, C["white"])
text(s, 0.8, 2.3, 11.2, 0.4, "Organizations de Keycloak, desplegado y probado como caja negra", 16.5, C["cover_sub"])
box(s, 0.75, 2.89, 0.75, 0.04, C["red"], rounded=False)
box(s, 0.75, 5.93, 11.83, 0.01, C["body"], rounded=False)
text(s, 5.6, 6.15, 7.7, 0.25, "INTEGRANTES GRUPO F", 10.5, C["sky2"], MONO)
text(s, 5.6, 6.42, 7.2, 0.7, "Juan David Carranza, Diana Fernanda Reyes, Andrés Mauricio Velandia, "
     "Jeyson Steven Amado, Luis Hernán Gómez, Sergio Arévalo", 13.5, C["cover_names"])
text(s, 0.8, 6.15, 4.5, 0.6, ["Software Quality 2026-II", "Universidad Nacional de Colombia"], 12, C["muted"])
notes(s, "(10 s) Pasar directo a la slide 1.")

# ---------- 1 · qué se probó ----------
s = base("1 · QUÉ SE PROBÓ", "Seis funcionalidades de Organizations, elegidas por riesgo")
table(s, 0.7, 1.6, 8.25, [0.55, 2.55, 5.15], [
    ["", "FUNCIONALIDAD", "POR QUÉ"],
    ["F1", "Crear una organización", "Muchas reglas de entrada; en la Entrega 2 un nombre largo dio **error 500**"],
    ["F2", "Gestionar dominios", "El dominio decide a qué organización pertenece un correo"],
    ["F3", "Gestionar miembros", "Quitar a un miembro gestionado **borra su cuenta**"],
    ["F4", "Invitar por correo", "**Riesgo más alto**: cruza API, correo y navegador; 2 defectos en la Entrega 2"],
    ["F5", "Habilitar / deshabilitar", "Control de acceso: decide quién puede entrar"],
    ["F6", "Eliminar una organización", "Borrado **irreversible** de cuentas"],
], size=12, row_h=0.5)
card(s, 9.2, 1.6, 3.43, 3.5, "14 requisitos", "FR-01 … FR-14", [
    "Cada uno citado a la documentación oficial de Keycloak.",
    "Lo que la documentación no dice se marcó como **[Suposición]** antes de ejecutar: 7 de 14 tienen alguna.",
], body_size=12.5)
callout(s, 5.45, 1.05, "**Fuera, por menor riesgo:** IdP externo (ya probado en la Entrega 2) · grupos y atributos "
        "(bajo impacto) · *claims* en *tokens* (afectan a las aplicaciones cliente). El enunciado pide ≥ 5; elegimos 6.", 13.5)
notes(s, "(55 s) El criterio es el impacto si falla: bloquear o borrar cuentas, o algo que ya falló antes. "
         "El enunciado pide al menos 5; elegimos 6. Ejemplo de suposición: 'el nombre es único' está documentado; "
         "'un nombre repetido se rechaza con un mensaje y no se crea nada' no lo está, y lo fijamos antes de correr.")

# ---------- 2 · diseño y resultados ----------
s = base("2 · DISEÑO Y RESULTADOS", "57 casos, cuatro técnicas: 56 PASS · 1 FAIL")
cw, gap, y = 2.85, 0.18, 1.6
for i, (t, tag, b) in enumerate([
    ("Partición de equivalencia", "ALIAS · DOMINIOS · CORREOS", "Alias: 4 clases inválidas (espacio, `\\`, control, `*` solo) y 3 válidas."),
    ("Valores límite", "DOMINIOS", "\"Máximo 10 partes\": 10 → se acepta; **11 → se rechaza**."),
    ("Transición de estados", "MEMBRESÍA", "Sin membresía → no gestionado ↔ gestionado → quitado; 3 transiciones inválidas."),
    ("Tabla de decisión", "ACCESO", "Habilitada × gestionado → ¿entra? Solo \"deshabilitada + gestionado\" no entra."),
]):
    card(s, 0.7 + i * (cw + gap), y, cw, 2.05, t, tag, b, body_size=12.5, title_size=14)
# franja de cifras: cuatro segmentos iguales, número arriba y etiqueta abajo
box(s, 0.7, 3.85, 11.93, 1.3, C["card"], C["line"])
seg = 11.93 / 4
for i, (num, lab, col) in enumerate([
    ("57", "casos: 51 por API + 6 por UI", C["dark"]), ("56", "PASS", C["green"]),
    ("1", "FAIL: un defecto real", C["red"]), ("14/14", "requisitos con casos", C["dark"]),
]):
    x = 0.7 + i * seg
    text(s, x, 3.93, seg, 0.65, num, 30, col, bold=True, align=PP_ALIGN.CENTER)
    text(s, x, 4.65, seg, 0.35, lab, 12, C["body"], align=PP_ALIGN.CENTER)
    if i:
        box(s, x, 4.05, 0.01, 0.9, C["line"], rounded=False)
callout(s, 5.4, 1.15, "**H-1, el único FAIL:** un dominio de 11 partes **se acepta** (201), aunque la documentación dice "
        "\"no más de 10\". Lo encontró el caso de valor límite, y falla igual en las 4 corridas. El test se queda en rojo: "
        "el esperado sale del requisito.", 13.5)
notes(s, "(55 s) Si sobra un segundo: la sesión exploratoria encontró un segundo defecto (H-2): un nombre de 256 "
         "caracteres da error 500 sin explicar el límite. Ningún requisito fija esa longitud, por eso ninguna técnica "
         "formal lo habría probado.")

# ---------- 3 · escenarios encadenados ----------
s = base("3 · ESCENARIOS ENCADENADOS", "Dos flujos E2E: por dónde entran y dónde se observan")


def comp(s, x, y, w, h, title, sub, steps="", fill=C["card"], line=C["line"], dashed=False, title_col=C["dark"]):
    b = box(s, x, y, w, h, fill, line)
    if dashed:
        b.line.dash_style = MSO_LINE.DASH
    text(s, x + 0.15, y + 0.08, w - 0.3, 0.3, title, 12.5, title_col, bold=True)
    if sub:
        text(s, x + 0.15, y + 0.36, w - 0.3, 0.25, sub, 9, C["muted"], MONO)
    if steps:
        text(s, x + 0.15, y + h - 0.3, w - 0.3, 0.25, steps, 9.5, C["red"], MONO, align=PP_ALIGN.RIGHT)
    return b


def arrow(s, x1, y1, x2, y2, color, dashed=False, head=True, width=1.75):
    cn = s.shapes.add_connector(MSO_CONNECTOR.STRAIGHT, Inches(x1), Inches(y1), Inches(x2), Inches(y2))
    cn.line.color.rgb = color
    cn.line.width = Pt(width)
    if dashed:
        cn.line.dash_style = MSO_LINE.DASH
    if head:
        ln = cn.line._get_or_add_ln()
        ln.append(ln.makeelement(qn("a:tailEnd"), {"type": "triangle", "w": "med", "len": "med"}))
    return cn


def label(s, x, y, w, txt, color=C["muted"], align=PP_ALIGN.CENTER):
    text(s, x, y, w, 0.22, txt, 9, color, MONO, align=align)


# componentes: el navegador (dos aplicaciones) y el servidor (tres interfaces)
comp(s, 0.7, 1.6, 1.85, 2.35, "Runner", "CONTENEDOR")
text(s, 0.85, 2.25, 1.6, 1.2, ["pytest + requests", "Selenium", "(Page Object)", "@pytest.mark.fr"], 10.5, C["body"], space=2)

box(s, 2.95, 1.45, 3.1, 2.6, C["card"], C["line"])
text(s, 3.1, 1.52, 2.9, 0.25, "CHROMIUM · LO QUE VE EL USUARIO", 9, C["muted"], MONO)
comp(s, 3.1, 1.85, 2.8, 0.95, "Consola de administración", "APP REACT · EL ADMIN", "A1 A4 · B1 B3 B4", fill=C["bg"])
comp(s, 3.1, 2.95, 2.8, 0.95, "Consola de cuenta", "APP REACT · LA PERSONA", "A3 · B2 B3 B4", fill=C["bg"])

box(s, 6.5, 1.45, 3.55, 2.6, C["card"], C["sky"])
text(s, 6.65, 1.52, 3.3, 0.25, "SERVIDOR KEYCLOAK :8080 · ENTRADA", 9, C["sky"], MONO)
comp(s, 6.65, 1.85, 3.25, 0.62, "API REST de administración", "", "", fill=C["bg"])
comp(s, 6.65, 2.55, 3.25, 0.82, "Login OIDC en 2 pasos", "① IDENTIDAD (ORGANIZATIONS)", "② contraseña · registro", fill=C["bg"])
comp(s, 6.65, 3.45, 3.25, 0.5, "Tokens (directo)", "", "", fill=C["bg"])
text(s, 8.25, 3.6, 1.55, 0.25, "casos por API", 9, C["muted"], MONO, align=PP_ALIGN.RIGHT)

comp(s, 10.5, 1.45, 2.13, 1.1, "PostgreSQL", "INTERNO · NO SE LEE", fill=C["bg"], line=C["muted"], dashed=True, title_col=C["muted"])
comp(s, 10.5, 2.95, 2.13, 1.1, "Mailpit", "OBSERVACIÓN", "A2", fill=C["callout"], line=C["sky"])

# estímulos (azul) y observaciones (rojo punteado)
arrow(s, 2.55, 2.2, 3.1, 2.2, C["sky"])                       # runner → navegador
label(s, 2.45, 2.27, 0.75, "Selenium")
arrow(s, 5.9, 2.2, 6.65, 2.15, C["sky"])                      # consola admin → API REST
label(s, 5.85, 1.88, 0.85, "HTTP")
arrow(s, 5.9, 3.3, 6.65, 2.95, C["sky"])                      # consola de cuenta → login
arrow(s, 6.65, 3.1, 5.9, 3.5, C["sky"])                       # login → vuelve a la consola de cuenta
label(s, 5.85, 3.55, 0.85, "OIDC")
arrow(s, 10.05, 1.95, 10.5, 1.95, C["muted"], dashed=True, width=1.25)
arrow(s, 10.05, 3.45, 10.5, 3.45, C["sky"])
label(s, 10.0, 3.15, 0.55, "SMTP")
# runner → servidor por HTTP (preparar y verificar), por debajo
arrow(s, 1.9, 3.95, 1.9, 4.22, C["sky"], head=False)
arrow(s, 1.9, 4.22, 8.3, 4.22, C["sky"], head=False)
arrow(s, 8.3, 4.22, 8.3, 4.05, C["sky"])
label(s, 2.6, 4.0, 3.5, "HTTP: prepara y verifica (API)", C["sky"], align=PP_ALIGN.LEFT)
# Mailpit → runner
arrow(s, 11.56, 4.05, 11.56, 4.45, C["red"], dashed=True, head=False)
arrow(s, 11.56, 4.45, 1.25, 4.45, C["red"], dashed=True, head=False)
arrow(s, 1.25, 4.45, 1.25, 3.95, C["red"], dashed=True)
label(s, 4.4, 4.47, 5.0, "observa: el buzón por destinatario (API de Mailpit)", C["red"])

# pasos
text(s, 0.7, 4.85, 5.85, 1.15, [
    "**A · Invitación → membresía** (U3)",
    "`A1` consola → API: invitar; ve *Pending*",
    "`A2` SMTP → Mailpit: llega 1 correo con el enlace",
    "`A3` enlace → registro (login) → consola de cuenta",
    "`A4` consola: es miembro; la invitación desaparece",
], 11, C["body"], space=0)
text(s, 6.78, 4.85, 5.85, 1.15, [
    "**B · Miembro → cuenta eliminada** (U4)",
    "`B1` consola → API: agregar; runner → API: gestionado",
    "`B2` consola de cuenta → login ① ② → entra",
    "`B3` consola: deshabilitar → login ①: \"Account is disabled\"",
    "`B4` consola: eliminar → API: la cuenta da 404; no entra",
], 11, C["body"], space=0)
callout(s, 6.1, 0.8, "**B no sale de Keycloak, pero cruza dos aplicaciones y dos interfaces:** el login real en dos "
        "pasos, que los casos por API no recorren (piden el *token* directo). Todo se verifica en la frontera, nunca en "
        "PostgreSQL. U3 → FR-07, FR-10, FR-12 · U4 → FR-07, FR-13, FR-14.", 12.5)
notes(s, "(55 s) Recorrer A: consola → API → correo en Mailpit → enlace → registro → consola de cuenta. Luego B: el admin "
         "actúa en su consola; la persona entra por SU consola, que la manda al login en dos pasos.\n\n"
         "SI PREGUNTAN si B vale la pena siendo todo Keycloak: 'B no cruza el correo, pero prueba el login real por el "
         "navegador, que con Organizations es en dos pasos y que los casos por API no recorren, porque piden el token "
         "directo. Ese escenario mostró que el sistema dice Account is disabled antes de pedir la contraseña (X18). Y cuando "
         "desconfiguramos el cliente de la consola de cuenta (E2.1), fallaron U3 y U4 y ninguno de los 51 casos de API. "
         "Prueba lo que hace un admin y lo que le pasa a otra persona.' Si insiste: las acciones del admin también se "
         "podrían hacer por API; el valor de B está en el lado de la persona.")

# ---------- 4 · implementación y ejecución ----------
s = base("4 · IMPLEMENTACIÓN Y EJECUCIÓN", "pytest para todo, Selenium solo para la UI")
W, H = 5.87, 1.75
card(s, 0.7, 1.55, W, H, "pytest + requests", "57 TESTS · 51 POR LA API",
     "La prueba habla con el sistema **desde afuera** (HTTP y navegador): su lenguaje no tiene que ser el del sistema "
     "(servidor Java, consolas JavaScript). Es el stack del laboratorio.", 12)
card(s, 6.76, 1.55, W, H, "Selenium 4.27 + Chromium", "6 ESCENARIOS DE UI · PAGE OBJECT",
     "5 páginas (consola, organizaciones, organización, login, enlace) con **todos** los selectores y esperas. "
     "Esperas **por condición** observable, nunca por tiempo fijo.", 12)
card(s, 0.7, 3.45, W, H, "conftest.py", "INFRAESTRUCTURA COMÚN",
     "Clientes de la API REST y del buzón · datos únicos por test · **criterio de entrada**: si el sistema no "
     "responde, todo es INCONCLUSO, nunca FAIL.", 12)
card(s, 6.76, 3.45, W, H, "Trazabilidad", "@pytest.mark.fr(\"FR-06\")",
     "Cada test declara los requisitos que verifica; al terminar, el runner genera la matriz "
     "requisito → casos → veredictos.", 12)
callout(s, 5.4, 1.15, "**Todo corre en un contenedor** del mismo Docker Compose (Python 3.12, Chromium *headless*): solo "
        "hace falta Docker Desktop. `bash scripts/run-system-tests.sh` → carpeta fechada con veredictos, matriz y capturas.", 13.5)
notes(s, "(60 s) ¿Por qué no Java o JS? Porque la prueba es de caja negra: no importa nada del código del sistema, solo "
         "habla HTTP y maneja un navegador. API para la amplitud: 51 casos en ≈ 5 s frente a 6 escenarios de UI en ≈ 27 s. "
         "La UI se reserva para lo que solo ella muestra.")

# ---------- 5 · control de los datos ----------
s = base("5 · CONTROL DE LOS DATOS DE PRUEBA", "Cada corrida parte de cero y ningún test pisa a otro")
cw, gap = 2.85, 0.18
for i, (t, tag, b) in enumerate([
    ("Un comando", "DOCKER COMPOSE", "`up -d --wait` → Keycloak + PostgreSQL + Mailpit, listo en **31 s**. `down -v` borra todo."),
    ("Realm base versionado", "ESTADO INICIAL CONOCIDO", "Un archivo del repositorio, importado al arrancar: 0 organizaciones, 0 usuarios."),
    ("Datos únicos por test", "SUFIJO ALEATORIO", "Cada nombre, dominio y correo lleva un sufijo propio: ningún test depende de otro ni del orden."),
    ("Observar solo lo propio", "FILTROS Y CONTEOS", "Buzón por destinatario, organizaciones por nombre exacto; conteos antes/después."),
]):
    card(s, 0.7 + i * (cw + gap), 1.6, cw, 2.35, t, tag, b, body_size=12.5)
# franja entrada / observación / interno
for i, (lab, val, col) in enumerate([
    ("PUNTO DE ENTRADA", "Keycloak: la UI y la API REST", C["sky"]),
    ("PUNTO DE OBSERVACIÓN", "Respuestas, pantallas y el buzón de Mailpit", C["sky"]),
    ("INTERNO", "PostgreSQL: ningún test lo lee", C["muted"]),
]):
    x = 0.7 + i * 4.03
    box(s, x, 4.3, 3.87, 0.9, C["card"], C["line"])
    text(s, x + 0.22, 4.42, 3.5, 0.25, lab, 10, col, MONO)
    text(s, x + 0.22, 4.7, 3.5, 0.4, val, 13, C["ink"])
callout(s, 5.45, 1.05, "Mailpit reemplaza al servidor de correo: **un correo enviado es una salida del sistema** que se puede "
        "observar. El veredicto sale solo de lo observable en la frontera.", 13.5)
notes(s, "(55 s) Un detalle real: Keycloak se declaraba 'listo' antes de cargar los datos; la primera corrida dio todo "
         "INCONCLUSO y corregimos la señal de 'listo'. Si preguntan por el monolito: esta slide muestra qué es el sistema "
         "y por dónde se estimula y se observa.")

# ---------- 6 · experimentos ----------
s = base("6 · EXPERIMENTOS", "Romper a propósito: ¿la suite detecta lo que debe?")
table(s, 0.7, 1.6, 11.93, [4.6, 7.33], [
    ["QUÉ SE ROMPIÓ", "QUÉ PASÓ"],
    ["Keycloak detenido", "**57 INCONCLUSO, 0 FAIL**: el criterio de entrada funciona"],
    ["Versión nueva con un defecto de límite", "**Solo** el caso de valor límite falla; la UI no lo ve"],
    ["URL pública distinta / cliente mal configurado", "**Solo** fallan los escenarios de UI; los 51 casos de API no cambian"],
    ["Esperas quitadas / `sleep(1)` fijo", "Sin esperas falla **al azar**; con `sleep`, pasa pero **≈ 50 % más lenta**"],
    ["Vigencia de invitaciones de 12 h → 10 min", "**Nada** cambia: ningún requisito la fija"],
], size=13, row_h=0.55, head_size=11, id_col=False)
text(s, 0.7, 5.05, 11.9, 0.3, "Cada experimento se aplicó, se corrió la suite y se revirtió; después, la suite volvió a dar "
     "los veredictos de referencia.", 12, C["muted"])
callout(s, 5.55, 1.05, "**La API y la UI ven defectos distintos:** la API da amplitud y precisión en los límites; la UI, la "
        "configuración y el recorrido de la persona. Y lo que ningún requisito dice, ningún test lo vigila.", 13.5)
notes(s, "(55 s) Cerrar con la última fila: la cobertura de requisitos no protege lo que los requisitos no dicen. "
         "'Gracias, ¿preguntas?'.")

prs.save(OUT)
print(f"Presentación generada: {OUT}")
