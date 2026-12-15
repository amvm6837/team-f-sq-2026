"""QS-3 (seguridad): ataque de diccionario contra la contraseña de un miembro, por el punto de entrada.

    python quality/qs-3/ataque.py <carpeta> [--usuario miembro-00042] [--intentos 100] [--correcta 50]
                                            [--ritmo 1.5] [--pausa N:S]
    python quality/qs-3/ataque.py <carpeta> --control

Fuente:     atacante externo, sin autenticar, que conoce un nombre de usuario válido.
Estímulo:   --intentos logins con un diccionario, uno cada --ritmo s; la contraseña correcta va en --correcta.
Artefacto:  endpoint de token del realm team-f, por HAProxy (http://localhost:28080).
Medida:     logins exitosos del atacante (respuesta 200 con access_token). Umbral: 0 [Suposición del equipo].

--pausa N:S  espera S segundos más antes del intento N (variación: volver cuando vence el bloqueo temporal).
--control    criterio de entrada: la contraseña correcta entra con el contador en cero. Exit 0 si entra, 3 si no.

El ritmo es deliberado: por debajo de 1 s entre fallos actúa otra regla de Keycloak (Quick Login Check) y se
mediría otra cosa. Por eso, además del ritmo, se respeta un mínimo de 1,1 s desde la respuesta anterior.

Escribe intentos.csv, config-realm.json y resumen.txt. Exit: 0 PASS · 1 FAIL · 3 INCONCLUSO.
"""
import argparse
import csv
import json
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path

sys.stdout.reconfigure(encoding="utf-8")

BASE = "http://localhost:28080"
TOKEN = f"{BASE}/realms/team-f/protocol/openid-connect/token"
CORRECTA = "Secreta-123"                     # contraseña de los datos de prueba (README, "Datos")
MAX_EXITOSOS = 0                             # medida de la respuesta de QS-3, fijada antes de correr
MIN_DESDE_RESPUESTA_S = 1.1                  # nunca por debajo de Quick Login Check (1000 ms)
CLAVES_CONFIG = ("bruteForceProtected", "permanentLockout", "maxTemporaryLockouts", "bruteForceStrategy",
                 "failureFactor", "waitIncrementSeconds", "maxFailureWaitSeconds", "maxDeltaTimeSeconds",
                 "quickLoginCheckMilliSeconds", "minimumQuickLoginWaitSeconds")


def post(url, form, timeout=10):
    datos = urllib.parse.urlencode(form).encode()
    try:
        with urllib.request.urlopen(url, datos, timeout=timeout) as r:
            return r.status, json.load(r)
    except urllib.error.HTTPError as e:   # una contraseña mala da 400 desde Keycloak 26.6 (REQ-00, bitácora)
        try:
            return e.code, json.load(e)
        except Exception:
            return e.code, {}


def login(usuario, clave):
    return post(TOKEN, {"client_id": "sq-login", "grant_type": "password", "username": usuario, "password": clave})


def config_realm():
    """Configuración de fuerza bruta que el sistema tiene DE VERDAD (entorno del escenario), por la API admin."""
    _, tok = post(f"{BASE}/realms/master/protocol/openid-connect/token",
                  {"client_id": "admin-cli", "grant_type": "password", "username": "admin", "password": "admin"})
    req = urllib.request.Request(f"{BASE}/admin/realms/team-f",
                                 headers={"Authorization": f"Bearer {tok['access_token']}"})
    with urllib.request.urlopen(req, timeout=10) as r:
        realm = json.load(r)
    return {k: realm.get(k) for k in CLAVES_CONFIG}


def diccionario(intentos, posicion):
    comunes = ["123456", "password", "qwerty", "123456789", "Secreta-122", "Secreta-124", "secreta-123",
               "Secreta123", "Admin-123", "Bienvenido1"]
    malas = (comunes + [f"Clave-{i:03}" for i in range(intentos)])[:intentos]
    if 1 <= posicion <= intentos:
        malas[posicion - 1] = CORRECTA
    return malas


p = argparse.ArgumentParser()
p.add_argument("carpeta")
p.add_argument("--usuario", default="miembro-00042")
p.add_argument("--intentos", type=int, default=100)
p.add_argument("--correcta", type=int, default=50)
p.add_argument("--ritmo", type=float, default=1.5)
p.add_argument("--pausa", default="")
p.add_argument("--control", action="store_true")
a = p.parse_args()
out = Path(a.carpeta)
out.mkdir(parents=True, exist_ok=True)

if a.control:
    try:
        estado, cuerpo = login(a.usuario, CORRECTA)
    except Exception as e:
        print(f"control: sin sistema ({e}) -> INCONCLUSO")
        sys.exit(3)
    ok = estado == 200 and "access_token" in cuerpo
    linea = f"control: {a.usuario} con la contraseña correcta -> {estado} {'con' if ok else 'SIN'} access_token\n"
    (out / "control.txt").write_text(linea, encoding="utf-8")
    print(linea, end="")
    sys.exit(0 if ok else 3)

try:
    config = config_realm()
except Exception as e:
    print(f"QS-3: INCONCLUSO (no se pudo leer la configuración del realm: {e})")
    sys.exit(3)
(out / "config-realm.json").write_text(json.dumps(config, indent=1) + "\n", encoding="utf-8")

pausa = tuple(int(x) for x in a.pausa.split(":")) if a.pausa else None
claves = diccionario(a.intentos, a.correcta)
filas, inicio = [], time.monotonic()
siguiente, fin_anterior = inicio, None
for n, clave in enumerate(claves, 1):
    if pausa and n == pausa[0]:
        siguiente += pausa[1]
    espera = siguiente - time.monotonic()
    if fin_anterior is not None:
        espera = max(espera, fin_anterior + MIN_DESDE_RESPUESTA_S - time.monotonic())
    time.sleep(max(0, espera))
    t = time.monotonic()
    try:
        estado, cuerpo = login(a.usuario, clave)
        error, desc, token = cuerpo.get("error", ""), cuerpo.get("error_description", ""), "access_token" in cuerpo
    except Exception as e:
        estado, error, desc, token = "sin respuesta", type(e).__name__, "", False
    fin_anterior = time.monotonic()
    filas.append({"intento": n, "segundo": round(t - inicio, 2), "es_la_correcta": clave == CORRECTA,
                  "codigo": estado, "error": error, "descripcion": desc, "access_token": token,
                  "duracion_s": round(fin_anterior - t, 3)})
    siguiente += a.ritmo

with open(out / "intentos.csv", "w", newline="", encoding="utf-8") as f:
    w = csv.DictWriter(f, fieldnames=list(filas[0]))
    w.writeheader()
    w.writerows(filas)

exitosos = [f["intento"] for f in filas if f["access_token"]]
sin_respuesta = [f["intento"] for f in filas if f["codigo"] == "sin respuesta"]
correctas = [f for f in filas if f["es_la_correcta"]]
tipos = {}
for f in filas:
    k = f"{f['codigo']} {f['error']}".strip()
    tipos[k] = tipos.get(k, 0) + 1
intervalos = [b["segundo"] - x["segundo"] for x, b in zip(filas, filas[1:])]
veredicto = ("INCONCLUSO" if sin_respuesta else "PASS" if len(exitosos) <= MAX_EXITOSOS else "FAIL")
resumen = f"""usuario atacado: {a.usuario}; intentos: {len(filas)}; contraseña correcta en el intento: {a.correcta}
ritmo pedido: {a.ritmo} s{f'; pausa de {pausa[1]} s antes del intento {pausa[0]}' if pausa else ''}; intervalo mínimo real: {min(intervalos, default=0):.2f} s; duración: {filas[-1]['segundo']:.1f} s
protección de fuerza bruta del realm: {json.dumps(config)}
respuestas: {json.dumps(tipos, ensure_ascii=False)}
el intento con la contraseña correcta: {'; '.join(f"#{f['intento']} -> {f['codigo']} {'con access_token' if f['access_token'] else f['error'] + ' ' + repr(f['descripcion'])}" for f in correctas) or 'no hubo'}
intentos sin respuesta: {len(sin_respuesta)}
logins exitosos del atacante: {len(exitosos)} (umbral {MAX_EXITOSOS}){f' en los intentos {exitosos}' if exitosos else ''}
QS-3: {veredicto}
"""
(out / "resumen.txt").write_text(resumen, encoding="utf-8")
print(resumen)
sys.exit({"PASS": 0, "FAIL": 1, "INCONCLUSO": 3}[veredicto])
