"""Táctica de QS-3: el realm de la base con la detección de fuerza bruta ACTIVADA (bloqueo temporal).

    python quality/qs-3/realm-bloqueo.py      # escribe deploy/overlays/qs-3-realm/team-f-realm.json

Lo monta deploy/overlays/qs-3-bloqueo.yml en lugar del realm de la base, que no se toca (base congelada).
Determinista: copia deploy/realm/team-f-realm.json y solo añade los campos de abajo.

Valores = los que Keycloak usa por defecto cuando se activa la protección, escritos explícitamente:
RealmManager.java:307-317 y brute-force.adoc ("Lockout temporarily", tabla de parámetros).
Con ellos, a 1,5 s por intento: el fallo 30 bloquea la cuenta 60 s; mientras dura el bloqueo los intentos se
rechazan con el mismo error y no cuentan; al vencer, cada fallo nuevo vuelve a bloquear.
"""
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent.parent
BLOQUEO = {
    "bruteForceProtected": True,
    "permanentLockout": False,               # bloqueo temporal, no permanente
    "maxTemporaryLockouts": 0,
    "bruteForceStrategy": "MULTIPLE",
    "failureFactor": 30,                     # Max Login Failures
    "waitIncrementSeconds": 60,              # Wait Increment
    "maxFailureWaitSeconds": 900,            # Max Wait
    "maxDeltaTimeSeconds": 43200,            # Failure Reset Time (12 h)
    "quickLoginCheckMilliSeconds": 1000,
    "minimumQuickLoginWaitSeconds": 60,
}

realm = json.loads((ROOT / "deploy/realm/team-f-realm.json").read_text(encoding="utf-8"))
realm.update(BLOQUEO)
out = ROOT / "deploy/overlays/qs-3-realm"
out.mkdir(parents=True, exist_ok=True)
(out / "team-f-realm.json").write_text(json.dumps(realm, ensure_ascii=False, indent=1) + "\n",
                                       encoding="utf-8", newline="\n")
print(f"{out / 'team-f-realm.json'}: {json.dumps(BLOQUEO)}")
