#!/usr/bin/env bash
# REQ-00 · Compila la distribución de Keycloak (quarkus/dist) desde una COPIA de ../keycloak.
#
#   docker compose --profile build run --rm --name d2-kc-dist kc-dist [--fresh]
#
# - /src/keycloak : ../keycloak montado SOLO LECTURA (nunca se compila ahí).
# - /build        : volumen team-f-delivery2_kc-build (copia + salidas).
# - /root/.m2     : volumen team-f-delivery2_m2-kc-build (caché Maven exclusiva de este build).
# Log completo: results/req-00/build-dist.log (lo escribe quien invoca, con tee).
set -euo pipefail

SRC=/src/keycloak
WORK=/build/keycloak
OUT=/build/out
COMMIT=d22c7c587818ecf3517c349e9efa199b24623bbe
TAR=keycloak-999.0.0-SNAPSHOT.tar.gz

ts() { date -Is; }
step() { echo; echo "### $(ts) $*"; }

# Scripts que faltan en la copia local respecto de upstream@d22c7c58 (medido en D1:
# delivery1/results/diff-copia-local-vs-upstream.txt, 125 rutas solo-upstream, 0 distintas).
# Sin ellos la distribución no trae bin/kc.sh, que es el ENTRYPOINT de la imagen.
# Formato: <hash de blob git esperado> <ruta>
MISSING_BIN=(
  "0540312daa22b5cda47f35f723b86b29e45a9e27 quarkus/dist/src/main/content/bin/kc.sh"
  "fed43b1b50a1cc54326cfa94002a2a90bdd9c78d quarkus/dist/src/main/content/bin/kc.bat"
  "b6b383a19bdc8c8a3bbd38a1c258032a5d57dd5d quarkus/dist/src/main/content/bin/federation-sssd-setup.sh"
  "92d554686f3bea32fcd21313c7cd4eb43d025d78 integration/client-cli/admin-cli/src/main/bin/kcadm.sh"
  "19e0310663b4254d89b9ee5eb7a522a9aa624b86 integration/client-cli/admin-cli/src/main/bin/kcadm.bat"
  "8fd510f91325d6384766abe20026051e215fb0e4 integration/client-cli/admin-cli/src/main/bin/kcreg.sh"
  "43e3dc750d9757cbe424610ba2b2b4eafdd00787 integration/client-cli/admin-cli/src/main/bin/kcreg.bat"
)

git_blob_sha1() { { printf 'blob %s\0' "$(stat -c%s "$1")"; cat "$1"; } | sha1sum | cut -d' ' -f1; }

T0=$(date +%s)
step "inicio REQ-00 build-dist (host=$(hostname), nproc=$(nproc), mem=$(free -g | awk '/Mem:/{print $2}')G)"
mvn -v
df -h /build /root/.m2 | sed 's/^/df: /'

if [[ "${1:-}" == "--fresh" ]]; then
  step "--fresh: borrando copia previa"
  rm -rf "$WORK" "$OUT"
fi

if [[ ! -f "$WORK/pom.xml" ]]; then
  step "copiando $SRC -> $WORK (sin target/, node_modules/, .wireit/, dist/ ni lib/ de js/)"
  mkdir -p "$WORK"
  (cd "$SRC" && tar -cf - \
      --exclude='./**/target' --exclude='target' \
      --exclude='node_modules' --exclude='.wireit' --exclude='.kiota' \
      --exclude='./js/**/dist' --exclude='./js/**/lib' --exclude='./js/**/coverage' \
      .) | (cd "$WORK" && tar -xf -)
  echo "copia: $(du -sh "$WORK" | cut -f1), archivos=$(find "$WORK" -type f | wc -l)"
else
  step "copia ya existe en $WORK (reutilizada; usar --fresh para rehacerla)"
fi

step "normalizando fin de línea: CRLF -> LF en los $(wc -l < /scripts/text-lf.lst) archivos que git guarda como texto LF"
# Sin esto, scripts como quarkus/dist/check-dev-dependencies.sh fallan en Linux
# ("/bin/bash: -: invalid option", primer intento: results/req-00/build-dist-intento1-crlf.log).
(cd "$WORK" && tr '\n' '\0' < /scripts/text-lf.lst | xargs -0 -P 8 -n 200 sed -i 's/\r$//')

step "verificando la copia contra el árbol git del commit del equipo ($(cat /scripts/team-commit.txt))"
bad=0; checked=0; skipped=0
while IFS=$'\t' read -r meta path; do
  mode=${meta%% *}; rest=${meta#* }; want=${rest%% *}
  if [[ "$mode" == "120000" ]]; then skipped=$((skipped+1)); continue; fi  # enlaces simbólicos
  f="$WORK/$path"
  if [[ ! -f "$f" ]]; then echo "FALTA $path"; bad=$((bad+1)); continue; fi
  [[ "$(git_blob_sha1 "$f")" == "$want" ]] || { echo "DISTINTO $path"; bad=$((bad+1)); }
  checked=$((checked+1))
done < /scripts/manifest.lst
echo "verificados=$checked distintos_o_faltantes=$bad enlaces_omitidos=$skipped"
[[ $bad -eq 0 ]] || { echo "ERROR: la copia no coincide byte a byte con el árbol git"; exit 6; }

step "restaurando scripts bin/ ausentes desde upstream@${COMMIT:0:8} y verificando hash de blob"
for entry in "${MISSING_BIN[@]}"; do
  want=${entry%% *}; path=${entry#* }
  dest="$WORK/$path"
  if [[ ! -f "$dest" ]]; then
    mkdir -p "$(dirname "$dest")"
    curl -fsSL "https://raw.githubusercontent.com/keycloak/keycloak/${COMMIT}/${path}" -o "$dest"
  fi
  got=$(git_blob_sha1 "$dest")
  if [[ "$got" != "$want" ]]; then
    echo "ERROR hash distinto en $path: esperado $want, obtenido $got"; exit 3
  fi
  echo "ok $want $path"
done

# Ninguna fuente de ../keycloak con CRLF debe acabar en un script de shell de la distribución.
step "fin de línea de los scripts de arranque en la copia"
for f in "$WORK/quarkus/dist/src/main/content/bin/kc.sh" "$WORK/integration/client-cli/admin-cli/src/main/bin/kcadm.sh"; do
  if grep -q $'\r' "$f"; then echo "ERROR CRLF en $f"; exit 4; fi
  echo "LF ok: ${f#$WORK/}"
done

step "mvn install de quarkus/deployment + quarkus/dist con dependencias (-am), sin tests"
cd "$WORK"
T1=$(date +%s)
mvn -B -nsu -Dstyle.color=never \
    -pl quarkus/deployment,quarkus/dist -am \
    -DskipTests -Dmaven.javadoc.skip=true -Dmaven.source.skip=true \
    -Dcheckstyle.skip -Dspotbugs.skip \
    install
T2=$(date +%s)

step "distribución"
mkdir -p "$OUT"
cp -f "quarkus/dist/target/$TAR" "$OUT/$TAR"
ls -l "$OUT/$TAR"
sha256sum "$OUT/$TAR" | tee "$OUT/$TAR.sha256"
tar -tzf "$OUT/$TAR" | grep -E '/bin/kc\.sh$|/version\.txt$|/lib/quarkus-run\.jar$' || { echo "ERROR: faltan archivos clave en el tar"; exit 5; }
tar -xzOf "$OUT/$TAR" "keycloak-999.0.0-SNAPSHOT/version.txt" | sed 's/^/version.txt: /'

# Node/pnpm: los descarga frontend-maven-plugin desde la red durante el build de js/.
step "Node/pnpm usados por el build de js/ (frontend-maven-plugin)"
find "$WORK/js" -maxdepth 3 -type d -name node -path '*/node' 2>/dev/null | head -3
for n in $(find "$WORK/js" -maxdepth 3 -type f -name node -perm -u+x 2>/dev/null | head -1); do echo "node: $($n --version)"; done
grep -E '<(node|pnpm)\.version>' "$WORK/js/pom.xml" || true

df -h /build /root/.m2 | sed 's/^/df: /'
du -sh /root/.m2 "$WORK" | sed 's/^/du: /'
step "fin: copia+preparación $((T1-T0)) s; mvn $((T2-T1)) s; total $(( $(date +%s)-T0 )) s"
