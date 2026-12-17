"""QS-4: un cliente que inicia sesión cada 500 ms mientras alguien despliega un cambio.

    python quality/qs-4/observador.py <carpeta de resultados> -- <comando de despliegue...>

Cada login sale a su hora aunque el anterior siga esperando (un hilo por intento): un sistema colgado no
esconde fallos. Fallo = cualquier cosa distinta de 200 con access_token, incluida la falta de respuesta en 10 s.
Escribe logins.csv y resumen.txt. Exit: 0 PASS, 1 FAIL, 3 INCONCLUSO (fallos antes del cambio).
"""
import json
import shutil
import subprocess
import sys
import threading
import time
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path

sys.stdout.reconfigure(encoding="utf-8")

URL = "http://localhost:28080/realms/team-f/protocol/openid-connect/token"
CADA_S, ANTES_S, DESPUES_S, ESPERA_S = 0.5, 10, 10, 10
MAX_FALLOS, MAX_DURACION_S = 0, 300          # medida de la respuesta de QS-4, fijada antes de correr

out = Path(sys.argv[1])
comando = sys.argv[sys.argv.index("--") + 1:]
comando[0] = shutil.which(comando[0]) or comando[0]   # en Windows, "bash" a secas abriría el de WSL
out.mkdir(parents=True, exist_ok=True)
muestras, hilos, activo = [], [], True


def pedir_token(**form):
    datos = urllib.parse.urlencode({"client_id": "sq-login", **form}).encode()
    with urllib.request.urlopen(URL, datos, timeout=ESPERA_S) as r:
        return json.load(r)


def login(n, t):
    inicio = time.monotonic()
    try:
        cuerpo = pedir_token(grant_type="password", username=f"miembro-{n % 1000 + 1:05}", password="Secreta-123")
        resultado = "200" if "access_token" in cuerpo else "200 sin token"
    except urllib.error.HTTPError as e:
        resultado = str(e.code)
    except Exception as e:
        resultado = f"sin respuesta ({type(e).__name__})"
    muestras.append((t, resultado, time.monotonic() - inicio))


def cliente():
    n, siguiente = 0, time.monotonic()
    while activo:
        hilo = threading.Thread(target=login, args=(n, siguiente))
        hilo.start()
        hilos.append(hilo)
        n, siguiente = n + 1, siguiente + CADA_S
        time.sleep(max(0, siguiente - time.monotonic()))


try:                                         # una sesión abierta antes del cambio: ¿sigue sirviendo después?
    sesion = pedir_token(grant_type="password", username="miembro-01000", password="Secreta-123")["refresh_token"]
except Exception as e:
    print(f"QS-4: INCONCLUSO (no hay sistema: {e})")
    sys.exit(3)
principal = threading.Thread(target=cliente)
principal.start()
time.sleep(ANTES_S)
inicio = time.monotonic()
with open(out / "despliegue.log", "w", encoding="utf-8") as log:
    rc = subprocess.run(comando, stdout=log, stderr=subprocess.STDOUT).returncode
fin = time.monotonic()
time.sleep(DESPUES_S)
activo = False
principal.join()
for h in hilos:
    h.join()

try:
    pedir_token(grant_type="refresh_token", refresh_token=sesion)
    sesion = "sí"
except Exception as e:
    sesion = f"no ({e})"

muestras.sort()
(out / "logins.csv").write_text("segundo,resultado,duracion_s\n" + "".join(
    f"{t - inicio:.1f},{r},{d:.3f}\n" for t, r, d in muestras), encoding="utf-8")
fallos = [(t, r) for t, r, _ in muestras if r != "200"]
previos = [f for f in fallos if f[0] < inicio]
durante = [f for f in fallos if f[0] >= inicio]
tipos = {r: sum(1 for _, x in durante if x == r) for r in sorted({r for _, r in durante})}
veredicto = ("INCONCLUSO" if previos or not muestras else
             "PASS" if rc == 0 and len(durante) <= MAX_FALLOS and fin - inicio <= MAX_DURACION_S else "FAIL")
resumen = f"""logins: {len(muestras)}; fallidos antes del cambio: {len(previos)}
logins fallidos desde el cambio: {len(durante)} (umbral {MAX_FALLOS}) {tipos or ''}
ventana con fallos: {f'{durante[-1][0] - durante[0][0] + CADA_S:.1f} s' if durante else '0 s'}
login más lento: {max(d for _, _, d in muestras):.2f} s
duración del despliegue: {fin - inicio:.1f} s (umbral {MAX_DURACION_S} s); exit del despliegue: {rc}
la sesión abierta antes del cambio se renueva después: {sesion}
QS-4: {veredicto}
"""
(out / "resumen.txt").write_text(resumen, encoding="utf-8")
print(resumen)
sys.exit({"PASS": 0, "FAIL": 1, "INCONCLUSO": 3}[veredicto])
