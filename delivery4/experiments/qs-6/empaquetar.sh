# Dentro del contenedor de build: compila todas las fuentes juntas y mete cada clase en el jar de su módulo.
set -eu
cd /src
find . -name '*.java' > /tmp/fuentes.txt
mkdir -p /out
javac -nowarn -proc:none -cp "/kc/main/*:/kc/boot/*" -d /out @/tmp/fuentes.txt
for modulo in $(find . -path '*/src/main/*' -type f | sed -E 's#^\./(.*)/src/main/.*#\1#' | sort -u); do
  case $modulo in
    model/jpa)         nombre=model-jpa ;;
    model/infinispan)  nombre=model-infinispan ;;
    model/storage-private) nombre=model-storage-private ;;
    core|services|server-spi|server-spi-private) nombre=$modulo ;;
    *) echo "módulo sin jar conocido: $modulo" >&2; exit 1 ;;
  esac
  jar=/kc/main/org.keycloak.keycloak-$nombre-999.0.0-SNAPSHOT.jar
  for f in $(cd "$modulo/src/main" && find . -name '*.java' | sed -E 's#^\./java/##; s#\.java$##'); do
    (cd /out && jar uf "$jar" "$f.class" $(ls "$f"\$*.class 2>/dev/null || true))
  done
  if [ -d "$modulo/src/main/resources" ]; then (cd "$modulo/src/main/resources" && jar uf "$jar" .); fi
  echo "actualizado $jar"
done
