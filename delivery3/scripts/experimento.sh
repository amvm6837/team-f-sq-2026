#!/usr/bin/env bash
# REQ-07 — Experimentos "romper a propósito" (Lab 3 §4.5 y §5.4), adaptados a Keycloak.
# Cada experimento: aplica la falla -> corre la suite (o la parte pertinente) -> REVIERTE -> verifica
# que el sistema volvió a su estado base. La corrida queda en results/<fecha>-<Exx>/.
#
#   bash scripts/experimento.sh E1.1   # inconcluso no es fallo: el punto de entrada detenido
#   bash scripts/experimento.sh E1.2   # una versión nueva con un defecto (una clase recompilada)
#   bash scripts/experimento.sh E1.3   # el entorno no es el de producción: frontendUrl publicado
#   bash scripts/experimento.sh E2.1   # un defecto que solo la UI muestra: account-console sin redirect
#   bash scripts/experimento.sh E2.2a  # esperar al sistema: sin espera
#   bash scripts/experimento.sh E2.2b  # esperar al sistema: tiempo fijo de 1 s
#   bash scripts/experimento.sh E2.3   # un cambio que la especificación no fija: vigencia de invitaciones
#
# El exit del script es el de la corrida de la suite (se espera != 0 en casi todos: es el punto).
set -uo pipefail
cd "$(dirname "$0")/.."

EXP="${1:?uso: experimento.sh E1.1|E1.2|E1.3|E2.1|E2.2a|E2.2b|E2.3}"
BASE_IMAGE=team-f/keycloak:999.0.0-SNAPSHOT-d22c7c58
RC() { docker compose --profile tests run --rm -T --entrypoint python system-tests ../scripts/realm_config.py "$@" 2>&1 | grep -v '^ Container '; }
suite() { bash scripts/run-system-tests.sh --label "$EXP" "$@"; }
redeploy() { docker compose up -d --wait 2>&1 | grep -v '^ Container ' ; }
log() { echo; echo "### [$EXP] $*"; }

rc=0
case "$EXP" in
  E1.1)
    log "detener el punto de entrada (keycloak)"
    docker compose stop keycloak
    suite -q; rc=$?
    log "revertir: arrancar keycloak y esperar a que esté sano"
    redeploy
    ;;

  E1.2)
    log "construir la versión con defecto: Organizations.java con 'parts < MIN_DOMAIN_PARTS' -> '<='"
    SRC=../keycloak/services/src/main/java/org/keycloak/organization/utils/Organizations.java
    tr -d '\r' < "$SRC" > experiments/e1.2/Organizations.orig.java          # la copia de Windows tiene CRLF
    sed 's/if (parts < MIN_DOMAIN_PARTS) {/if (parts <= MIN_DOMAIN_PARTS) {/' experiments/e1.2/Organizations.orig.java > experiments/e1.2/Organizations.java
    diff experiments/e1.2/Organizations.orig.java experiments/e1.2/Organizations.java | tee experiments/e1.2/mutacion.diff
    rm experiments/e1.2/Organizations.orig.java
    [[ $(grep -c '^>' experiments/e1.2/mutacion.diff) -eq 1 ]] || { echo "la mutación no aplicó"; exit 9; }
    docker build -q -t "$BASE_IMAGE-E1.2" --build-arg BASE="$BASE_IMAGE" experiments/e1.2 || exit 9
    rm experiments/e1.2/Organizations.java
    log "desplegar la versión nueva"
    KC_IMAGE="$BASE_IMAGE-E1.2" docker compose up -d --wait keycloak 2>&1 | grep -v '^ Container '
    KC_IMAGE="$BASE_IMAGE-E1.2" suite; rc=$?
    log "revertir: volver a desplegar la versión bajo prueba"
    redeploy
    ;;

  E1.3)
    log "publicar el realm en la URL 'de producción' (frontendUrl=http://localhost:18080)"
    RC set 'attributes={"frontendUrl": "http://localhost:18080"}'
    suite; rc=$?
    log "revertir"
    RC set 'attributes={"frontendUrl": ""}'
    ;;

  E2.1)
    log "account-console sin redirect URIs válidas"
    RC client account-console get redirectUris
    RC client account-console set 'redirectUris=[]'
    suite; rc=$?
    log "revertir"
    RC client account-console set 'redirectUris=["/realms/team-f/account/*"]'
    ;;

  E2.2a)
    log "Page Object sin esperar al sistema (E22_WAIT=none)"
    E22_WAIT=none suite -k ui_scenarios; rc=$?
    ;;

  E2.2b)
    log "Page Object con un tiempo fijo de 1 s en lugar de una condición (E22_WAIT=sleep1)"
    E22_WAIT=sleep1 suite -k ui_scenarios; rc=$?
    ;;

  E2.3)
    log "invitaciones con 10 min de vigencia en lugar de 12 h (actionTokenGeneratedByAdminLifespan)"
    RC get actionTokenGeneratedByAdminLifespan
    RC set actionTokenGeneratedByAdminLifespan=600
    suite; rc=$?
    log "revertir"
    RC set actionTokenGeneratedByAdminLifespan=43200
    ;;

  *) echo "experimento desconocido: $EXP"; exit 2 ;;
esac

log "estado después de revertir"
docker compose ps --format '{{.Service}}  {{.Image}}  {{.Status}}'
exit $rc
