"""QS-5: integra una aplicación nueva y mide cuánto costó y a quién más afectó.

    python quality/qs-5/integrar.py <aplicacion> <guia|propio|scope> <carpeta de resultados>

guia:   lo que indica la guía de Keycloak: crear el cliente y editar el mapper del scope compartido `organization`.
propio: táctica: la aplicación trae su propio mapper dentro de su cliente; el scope compartido no se toca.
scope:  táctica, para quien exige el claim `organization`: un scope propio que pide en lugar del compartido.

Requiere el sistema recién desplegado. Exit: 0 PASS, 1 FAIL, 3 INCONCLUSO (la precondición no se cumple).
"""
import base64
import json
import subprocess
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path

sys.stdout.reconfigure(encoding="utf-8")
app, modo, out = sys.argv[1], sys.argv[2], Path(sys.argv[3])
BASE, USUARIO, ALIAS = "http://localhost:28080", "miembro-00001", "org-001"
ADMIN = f"{BASE}/admin/realms/team-f"
MAPPER = "oidc-organization-membership-mapper"
CAMBIAN_SIEMPRE = {"exp", "iat", "auth_time", "jti", "sid", "at_hash"}
MAX_OBJETOS = 3                                          # medida de la respuesta de QS-5, fijada antes de integrar
contrato = json.loads((Path(__file__).parent / f"contratos/{app}.json").read_text(encoding="utf-8"))
opcion = {"plan": "addOrganizationAttributes", "id": "addOrganizationId", "domain": "addOrganizationDomain"}
opciones = {opcion[d]: "true" for d in contrato["datos"] if d in opcion}


def pedir(metodo, url, cuerpo=None, form=None, token=None):
    cab = {"Authorization": f"Bearer {token}"} if token else {}
    datos = urllib.parse.urlencode(form).encode() if form else None
    if cuerpo is not None:
        datos, cab["Content-Type"] = json.dumps(cuerpo).encode(), "application/json"
    with urllib.request.urlopen(urllib.request.Request(url, datos, cab, method=metodo), timeout=30) as r:
        texto = r.read()
        return json.loads(texto) if texto else None


def claims(jwt):
    p = jwt.split(".")[1]
    return json.loads(base64.urlsafe_b64decode(p + "=" * (-len(p) % 4)))


def entrar(cliente, scope="organization"):
    r = pedir("POST", f"{BASE}/realms/team-f/protocol/openid-connect/token", form={
        "grant_type": "password", "client_id": cliente, "username": USUARIO, "password": "Secreta-123",
        "scope": f"openid {scope}"})
    return {"id_token": claims(r["id_token"]), "access_token": claims(r["access_token"])}


def estables(tokens):
    return {t: {k: v for k, v in c.items() if k not in CAMBIAN_SIEMPRE} for t, c in tokens.items()}


def objetos():
    """Clientes, scopes y mappers del realm, cada uno como un objeto contable."""
    r = pedir("POST", f"{ADMIN}/partial-export?exportClients=true", token=admin)
    res = {}
    for tipo, lista in (("cliente", r["clients"]), ("scope", r["clientScopes"])):
        for o in lista:
            nombre = f"{tipo} {o.get('clientId') or o['name']}"
            for m in o.pop("protocolMappers", []):
                res[f"mapper {m['name']} ({nombre})"] = m
            for lista_scopes in ("defaultClientScopes", "optionalClientScopes"):
                o.get(lista_scopes, []).sort()           # Keycloak no garantiza su orden: no es un cambio
            res[nombre] = o
    return res


def contenedores():
    ids = subprocess.run(["docker", "compose", "ps", "-q", "keycloak"], capture_output=True, text=True, check=True).stdout.split()
    return subprocess.run(["docker", "inspect", "--format", "{{.Id}} {{.Image}} {{.State.StartedAt}} {{.RestartCount}}", *ids],
                          capture_output=True, text=True, check=True).stdout


def buscar(dic, ruta):
    for parte in ruta.format(alias=ALIAS).split("."):
        if not isinstance(dic, dict) or parte not in dic:
            return None
        dic = dic[parte]
    return dic


try:
    admin = pedir("POST", f"{BASE}/realms/master/protocol/openid-connect/token", form={
        "grant_type": "password", "client_id": "admin-cli", "username": "admin", "password": "admin"})["access_token"]
    antes, objetos_antes, cont_antes = entrar("sq-login"), objetos(), contenedores()
    org = next(o for o in pedir("GET", f"{ADMIN}/organizations?search={ALIAS}&exact=true", token=admin))
    org = pedir("GET", f"{ADMIN}/organizations/{org['id']}", token=admin)
    # Control: dos tokens seguidos sin cambiar nada deben ser iguales; si no, la comparación no sirve.
    if estables(entrar("sq-login")) != estables(antes) or f"cliente {app}" in objetos_antes:
        raise RuntimeError("el sistema no está recién desplegado o la comparación de tokens no es estable")
except Exception as e:
    print(f"QS-5: INCONCLUSO ({e})")
    sys.exit(3)

# --- la integración ---
inicio = time.monotonic()
cliente = {"clientId": app, "publicClient": True, "directAccessGrantsEnabled": True, "redirectUris": ["http://localhost/*"]}
if modo not in ("guia", "propio", "scope"):
    sys.exit("modo desconocido: " + modo)
pedido = f"organizacion-{app}" if modo == "scope" else "organization"
mapper_propio = {
    "name": f"organizacion-{app}", "protocol": "openid-connect", "protocolMapper": MAPPER,
    "config": {"claim.name": contrato["claim"], "jsonType.label": "JSON", "multivalued": "true",
               "id.token.claim": "true", "access.token.claim": "false", **opciones}}
if modo == "propio":
    cliente["protocolMappers"] = [mapper_propio]
pedir("POST", f"{ADMIN}/clients", cliente, token=admin)
if modo == "scope":
    pedir("POST", f"{ADMIN}/client-scopes", {"name": pedido, "protocol": "openid-connect",
                                             "protocolMappers": [mapper_propio]}, token=admin)
    sid = next(s["id"] for s in pedir("GET", f"{ADMIN}/client-scopes", token=admin) if s["name"] == pedido)
    cid = pedir("GET", f"{ADMIN}/clients?clientId={app}", token=admin)[0]["id"]
    pedir("PUT", f"{ADMIN}/clients/{cid}/optional-client-scopes/{sid}", token=admin)
if modo == "guia":
    scope = next(s for s in pedir("GET", f"{ADMIN}/client-scopes", token=admin) if s["name"] == "organization")
    mapper = next(m for m in scope["protocolMappers"] if m["protocolMapper"] == MAPPER)
    mapper["config"].update(opciones)
    pedir("PUT", f"{ADMIN}/client-scopes/{scope['id']}/protocol-mappers/models/{mapper['id']}", mapper, token=admin)
duracion = time.monotonic() - inicio

# --- las medidas ---
recibido, despues, objetos_despues = entrar(app, pedido), entrar("sq-login"), objetos()
esperado = {"id": org["id"], "plan": org["attributes"]["plan"], "domain": org["domains"][0]["name"]}
datos = {d: (v := buscar(recibido["id_token"], ruta)) is not None and (d == "alias" or v == esperado[d])
         for d, ruta in contrato["datos"].items()}
tocados = sorted(k for k in objetos_antes.keys() | objetos_despues.keys() if objetos_antes.get(k) != objetos_despues.get(k))
detalle = {k: {c: [objetos_antes[k].get(c), objetos_despues[k].get(c)] for c in objetos_antes[k].keys() | objetos_despues[k].keys()
               if objetos_antes[k].get(c) != objetos_despues[k].get(c)} for k in tocados if k in objetos_antes and k in objetos_despues}
a, b = estables(antes), estables(despues)
cambios = [f"{t}.{k}: {json.dumps(a[t].get(k))} -> {json.dumps(b[t].get(k))}"
           for t in a for k in sorted(a[t].keys() | b[t].keys()) if a[t].get(k) != b[t].get(k)]
mismo = contenedores() == cont_antes                     # misma imagen y mismo arranque: sin código nuevo ni reinicio
ok = all(datos.values()) and mismo and len(tocados) <= MAX_OBJETOS and not cambios
resumen = f"""aplicación: {app}; forma de integrar: {modo}; scope que pide: {pedido}; tiempo de las llamadas: {duracion:.2f} s
datos del contrato: {sum(datos.values())} de {len(datos)} {datos}
misma imagen y sin reinicios: {'sí' if mismo else 'NO'}
objetos creados o modificados: {len(tocados)} (umbral {MAX_OBJETOS}) {tocados}
cambios en el token de sq-login: {len(cambios)} (umbral 0)
{''.join('  ' + c + chr(10) for c in cambios)}QS-5: {'PASS' if ok else 'FAIL'}
"""
out.mkdir(parents=True, exist_ok=True)
(out / "resumen.txt").write_text(resumen, encoding="utf-8")
(out / "tokens.json").write_text(json.dumps({"sq-login antes": antes, "sq-login después": despues, app: recibido},
                                            indent=1, ensure_ascii=False), encoding="utf-8")
(out / "objetos-modificados.json").write_text(json.dumps(detalle, indent=1, ensure_ascii=False), encoding="utf-8")
print(resumen)
sys.exit(0 if ok else 1)
