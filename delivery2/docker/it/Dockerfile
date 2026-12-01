# Imagen del runner `it` (REQ-01): la misma base Maven/JDK de D1 (D-3) + las librerías del
# sistema que Chromium necesita para Playwright-Java (D-5) + el CLI de Docker (solo para que el
# runner verifique la limpieza, SM-4; Testcontainers usa el socket directamente, no el CLI).
#
# Por qué una imagen derivada: maven:3.9.11-eclipse-temurin-21 (Ubuntu 24.04) no trae libnss3,
# libgbm1, libasound2t64, etc.; sin ellas Chromium no arranca. Los navegadores NO se meten en la
# imagen: se descargan a un volumen (PLAYWRIGHT_BROWSERS_PATH) con el comando documentado en
# ../../README.md, para que la imagen no cambie al cambiar de navegador.
FROM maven:3.9.11-eclipse-temurin-21@sha256:6fdc855a6ed81d288ca7ca37ac6ff5e9308b612485c0801d70b25a858c83d237

# 1) Dependencias de sistema de Chromium, según Playwright 1.65.1 (ver pw-deps/pom.xml).
#    El repositorio Maven temporal se borra para no dejar la caché dentro de la imagen.
#    libatomic1 va primero: el Node embebido del driver de Playwright-Java la necesita para
#    arrancar y la imagen Maven no la trae (falló con "libatomic.so.1: cannot open shared object").
COPY pw-deps/pom.xml /tmp/pw-deps/pom.xml
RUN apt-get update && apt-get install -y --no-install-recommends libatomic1 \
 && mvn -B -q -f /tmp/pw-deps/pom.xml -Dmaven.repo.local=/tmp/pw-m2 \
        org.codehaus.mojo:exec-maven-plugin:3.5.1:java \
        -Dexec.mainClass=com.microsoft.playwright.CLI -Dexec.args="install-deps chromium" \
 && rm -rf /tmp/pw-deps /tmp/pw-m2 /var/lib/apt/lists/*

# 2) CLI de Docker, binario estático oficial con versión fija (solo el cliente; el demonio es el
#    de Docker Desktop vía el socket montado). API 1.47 ≥ mínimo 1.44 que exige Docker Engine 29.
ARG DOCKER_CLI_VERSION=27.5.1
RUN curl -fsSL "https://download.docker.com/linux/static/stable/x86_64/docker-${DOCKER_CLI_VERSION}.tgz" \
      | tar -xz -C /usr/local/bin --strip-components=1 docker/docker \
 && docker --version

ENV PLAYWRIGHT_BROWSERS_PATH=/ms-playwright

COPY pw-install /usr/local/bin/pw-install
RUN sed -i 's/\r$//' /usr/local/bin/pw-install && chmod +x /usr/local/bin/pw-install
