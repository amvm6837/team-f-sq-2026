"""Genera el realm de prueba: el de D3 + N usuarios + 100 organizaciones de 10 miembros.

    python scripts/generar-realm.py                       # base: 1.000 usuarios -> deploy/realm/
    python scripts/generar-realm.py 10000 otra/carpeta    # variación de volumen (QS-1)

El JSON está versionado: solo hace falta correr esto para cambiar los datos.
Determinista: mismo N, mismo archivo. Usuarios miembro-00001..N, contraseña Secreta-123;
organizaciones org-001..100, con dominio org-XXX.test y atributo `plan`. Los miembros son siempre los
primeros 1.000 usuarios: con N mayor solo crece el realm. (Importar miembros cuesta miembros x usuarios:
Keycloak consulta cada uno y Hibernate revisa todo lo cargado, DefaultExportImportManager.java:1834.)
"""
import json
import sys
from pathlib import Path

ORGS = 100
MIEMBROS = 1000
ROOT = Path(__file__).resolve().parent.parent
n = int(sys.argv[1]) if len(sys.argv) > 1 else 1000
out = Path(sys.argv[2]) if len(sys.argv) > 2 else ROOT / "deploy/realm"

realm = json.loads((ROOT.parent / "delivery3/deploy/realm/team-f-realm.json").read_text(encoding="utf-8"))
realm["displayName"] = "Team F - Delivery 4"
# No se fija bruteForceProtected: QS-3 mide la configuración por defecto de Keycloak.

def org_of(i):
    return (i - 1) % ORGS + 1

# Secreta-123 hasheada por la propia imagen bajo prueba con su política por defecto (argon2id, 5 iteraciones,
# 7168 KB), para no hashear N veces en cada arranque. Verificarla en cada login cuesta lo mismo, que es lo
# que miden QS-1 y QS-2. Todos comparten sal: son datos de prueba.
CREDENTIAL = {
    "type": "password",
    "secretData": json.dumps({"value": "0nb5VW/DQWJxfYhc5aQJr1Wc3KwQASqp9PACw1I2Qcs=",
                              "salt": "R8jiy7lbM4WzmAvuylXLZg==", "additionalParameters": {}}),
    "credentialData": json.dumps({"hashIterations": 5, "algorithm": "argon2", "additionalParameters": {
        "hashLength": ["32"], "memory": ["7168"], "type": ["id"], "version": ["1.3"], "parallelism": ["1"]}}),
}

realm["users"] = [{
    "username": f"miembro-{i:05}", "email": f"miembro-{i:05}@org-{org_of(i):03}.test",
    "firstName": "Miembro", "lastName": f"{i:05}", "enabled": True, "emailVerified": True,
    "realmRoles": ["default-roles-team-f"],
    "credentials": [CREDENTIAL],
} for i in range(1, n + 1)]
realm["organizations"] = [{
    "name": f"org-{o:03}", "alias": f"org-{o:03}", "enabled": True,
    "domains": [{"name": f"org-{o:03}.test", "verified": True}],
    "attributes": {"plan": ["premium" if o % 2 else "basico"]},
    "members": [{"username": f"miembro-{i:05}", "membershipType": "UNMANAGED"} for i in range(o, MIEMBROS + 1, ORGS)],
} for o in range(1, ORGS + 1)]

out.mkdir(parents=True, exist_ok=True)
(out / "team-f-realm.json").write_text(json.dumps(realm, ensure_ascii=False, indent=1) + "\n", encoding="utf-8", newline="\n")
print(f"{out / 'team-f-realm.json'}: {n} usuarios, {ORGS} organizaciones")
