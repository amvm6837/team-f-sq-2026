"""Lee o cambia atributos del realm bajo prueba por la Admin REST (lo usan los experimentos E2.x).

    python realm_config.py get registrationAllowed actionTokenGeneratedByAdminLifespan
    python realm_config.py set registrationAllowed=false
    python realm_config.py set actionTokenGeneratedByAdminLifespan=null     # volver al valor por defecto
    python realm_config.py client account-console get redirectUris
    python realm_config.py client account-console set 'redirectUris=[]'

No es un test: es la "mano" que rompe algo a propósito y lo restaura. Corre dentro del contenedor
system-tests (BASE_URL=http://keycloak:8080) o en el host (BASE_URL=http://localhost:18080).
"""
import json
import os
import sys

import requests

BASE_URL = os.environ.get("BASE_URL", "http://localhost:18080").rstrip("/")
REALM = os.environ.get("REALM", "team-f")


def token():
    raw = requests.post(f"{BASE_URL}/realms/master/protocol/openid-connect/token", timeout=15, data={
        "grant_type": "password", "client_id": "admin-cli", "username": "admin", "password": "admin"})
    raw.raise_for_status()
    return {"Authorization": f"Bearer {raw.json()['access_token']}"}


def main(action, *pairs):
    url = f"{BASE_URL}/admin/realms/{REALM}"
    if action == "client":                       # client <clientId> get|set ...
        client_id, action, pairs = pairs[0], pairs[1], pairs[2:]
        found = requests.get(f"{url}/clients", params={"clientId": client_id}, headers=token(), timeout=15).json()
        url = f"{url}/clients/{found[0]['id']}"
        realm = requests.get(url, headers=token(), timeout=15).json()
        if action == "set":
            for pair in pairs:
                key, value = pair.split("=", 1)
                realm[key] = json.loads(value)
            response = requests.put(url, headers=token(), json=realm, timeout=15)
            after = requests.get(url, headers=token(), timeout=15).json()
            print(f"PUT {response.status_code} -> " + json.dumps({p.split('=')[0]: after.get(p.split('=')[0]) for p in pairs}))
            return 0 if response.status_code == 204 else 1
        print(json.dumps({k: realm.get(k) for k in pairs}))
        return 0
    realm = requests.get(url, headers=token(), timeout=15).json()
    if action == "get":
        print(json.dumps({k: realm.get(k) for k in pairs}))
        return 0
    changes = {}
    for pair in pairs:
        key, value = pair.split("=", 1)
        changes[key] = json.loads(value)
    response = requests.put(url, headers=token(), json=changes, timeout=15)
    after = requests.get(url, headers=token(), timeout=15).json()
    print(f"PUT {response.status_code} -> " + json.dumps({k: after.get(k) for k in changes}))
    return 0 if response.status_code == 204 else 1


if __name__ == "__main__":
    sys.exit(main(*sys.argv[1:]))
