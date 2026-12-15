#!/bin/bash
# java-tests: compila y prueba el módulo keycloak/services con Maven dentro del contenedor.
#
#   docker compose run --rm java-tests build        # 1a vez: compila services y SOLO sus módulos
#                                                   # dependientes (-am) e instala en ~/.m2 (volumen m2-cache)
#   docker compose run --rm java-tests compile      # recompila services (usa ~/.m2, sin -am)
#   docker compose run --rm java-tests test [Patrón] # ejecuta tests de services; por defecto $JAVA_TESTS
#   docker compose run --rm java-tests mvn <args>   # comando Maven libre (diagnóstico)
#
# -nsu: nunca reemplazar los 999.0.0-SNAPSHOT instalados localmente por snapshots remotos.
# Se omiten tests ajenos al equipo: en "build" con -DskipTests, en "test" filtrando con -Dtest.
set -uo pipefail

# useIncrementalCompilation=false: en maven-compiler 3.x significa "recompilar SOLO los fuentes modificados"
# (con true, cualquier cambio recompila los 1630 fuentes de services, ~5 min). Suficiente para tests y
# experimentos que cambian cuerpos de métodos; para un build limpio usar "build".
MVN=(mvn -B -nsu -Dstyle.color=never -Dmaven.compiler.useIncrementalCompilation=false)
SKIP_EXTRAS=(-Dcheckstyle.skip -Dspotbugs.skip -Dmaven.javadoc.skip=true -Dmaven.source.skip=true -Denforcer.skip=false)
cmd="${1:-test}"; shift || true

t0=$(date +%s)
case "$cmd" in
  build)
    "${MVN[@]}" -pl services -am install -DskipTests "${SKIP_EXTRAS[@]}" "$@" ;;
  compile)
    "${MVN[@]}" -pl services test-compile "${SKIP_EXTRAS[@]}" "$@" ;;
  test)
    pattern="${1:-${JAVA_TESTS:-}}"
    [[ -z "$pattern" ]] && { echo "java-tests: indique el patrón de tests (arg o JAVA_TESTS)"; exit 2; }
    [[ $# -gt 0 ]] && shift
    # Reportes de corridas anteriores fuera: un XML viejo nunca debe contarse como veredicto de esta corrida.
    rm -f services/target/surefire-reports/TEST-*.xml services/target/surefire-reports/*.txt
    "${MVN[@]}" -pl services test "${SKIP_EXTRAS[@]}" -Dtest="$pattern" -Dsurefire.failIfNoSpecifiedTests=false "$@" ;;
  mvn)
    "${MVN[@]}" "$@" ;;
  *)
    echo "java-tests: comando desconocido '$cmd' (build|compile|test|mvn)"; exit 2 ;;
esac
rc=$?
echo "[java-tests] '$cmd' terminó con código $rc en $(( $(date +%s) - t0 )) s"
exit $rc
