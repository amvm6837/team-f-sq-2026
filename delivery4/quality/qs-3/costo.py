"""QS-3: costo de la táctica para los usuarios legítimos. Mide; no es el veredicto de QS-3.

    python quality/qs-3/costo.py <carpeta>

Corre contra lo que esté desplegado (base o con qs-3-bloqueo.yml) para comparar. Cada sonda usa su propio
usuario, así que no hace falta reiniciar entre ellas; sí antes de correr el script.
  C1  Denegación de servicio: un atacante falla 30 veces sobre miembro-00101 (1,5 s); justo después, el dueño
      entra con su contraseña. ¿Entra? Si no, se reintenta cada 5 s hasta 180 s: cuánto tiempo queda fuera.
  C2  Usuario que se equivoca: miembro-00102 falla 3 veces (cada 3 s) y luego acierta. ¿Entra?
  C3  Reintento rápido: miembro-00103 falla 2 veces seguidas (0,3 s entre ellas) y acierta 1,5 s después.
      Con la táctica actúa Quick Login Check (< 1000 ms -> bloqueo de 60 s). ¿Entra? ¿Cuánto espera?
Escribe costo.txt. Exit 0, o 3 si no hay sistema.
"""
import json
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path

sys.stdout.reconfigure(encoding="utf-8")
TOKEN = "http://localhost:28080/realms/team-f/protocol/openid-connect/token"
CORRECTA, MALA = "Secreta-123", "Clave-incorrecta"


def entra(usuario, clave):
    datos = urllib.parse.urlencode({"client_id": "sq-login", "grant_type": "password",
                                    "username": usuario, "password": clave}).encode()
    try:
        with urllib.request.urlopen(TOKEN, datos, timeout=10) as r:
            return "access_token" in json.load(r)
    except urllib.error.HTTPError:
        return False


def hasta_que_entre(usuario, cada_s, max_s):
    inicio = time.monotonic()
    while time.monotonic() - inicio <= max_s:
        if entra(usuario, CORRECTA):
            return time.monotonic() - inicio
        time.sleep(cada_s)
    return None


out = Path(sys.argv[1])
out.mkdir(parents=True, exist_ok=True)
try:
    entra("miembro-00100", MALA)
except Exception as e:
    print(f"sin sistema: {e}")
    sys.exit(3)
lineas = []

for _ in range(30):
    entra("miembro-00101", MALA)
    time.sleep(1.5)
inmediato = entra("miembro-00101", CORRECTA)
espera = 0.0 if inmediato else hasta_que_entre("miembro-00101", 5, 180)
lineas.append(f"C1 dueño tras 30 fallos del atacante: entra de inmediato: {'sí' if inmediato else 'no'}; "
              f"queda fuera: {'0 s' if inmediato else (f'{espera:.0f} s' if espera is not None else 'más de 180 s')}")

for _ in range(3):
    entra("miembro-00102", MALA)
    time.sleep(3)
lineas.append(f"C2 usuario que falla 3 veces y acierta: entra: {'sí' if entra('miembro-00102', CORRECTA) else 'no'}")

entra("miembro-00103", MALA)
time.sleep(0.3)
entra("miembro-00103", MALA)
time.sleep(1.5)
inmediato = entra("miembro-00103", CORRECTA)
espera = 0.0 if inmediato else hasta_que_entre("miembro-00103", 5, 120)
lineas.append(f"C3 reintento rápido (2 fallos a 0,3 s) y acierta: entra de inmediato: {'sí' if inmediato else 'no'}; "
              f"queda fuera: {'0 s' if inmediato else (f'{espera:.0f} s' if espera is not None else 'más de 120 s')}")

texto = "\n".join(lineas) + "\n"
(out / "costo.txt").write_text(texto, encoding="utf-8")
print(texto, end="")
