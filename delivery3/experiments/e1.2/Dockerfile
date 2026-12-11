# E1.2 "Una versión nueva con un defecto" (Lab 3 §4.5): la imagen bajo prueba con UNA clase recompilada.
# La fuente mutada (Organizations.java) la deja aquí scripts/experimento.sh, copiada de ../keycloak con
# un solo cambio (sed): `parts < MIN_DOMAIN_PARTS` -> `parts <= MIN_DOMAIN_PARTS`. ../keycloak no se toca.
ARG BASE=team-f/keycloak:999.0.0-SNAPSHOT-d22c7c58
FROM ${BASE} AS kc

FROM eclipse-temurin:21-jdk-alpine AS build
COPY --from=kc /opt/keycloak/lib/lib/main /kc/main
COPY Organizations.java /src/org/keycloak/organization/utils/Organizations.java
RUN javac -nowarn -proc:none -cp "/kc/main/*" -d /out /src/org/keycloak/organization/utils/Organizations.java \
 && cd /out && jar uf /kc/main/org.keycloak.keycloak-services-999.0.0-SNAPSHOT.jar org/keycloak/organization/utils/*.class

FROM ${BASE}
COPY --from=build /kc/main/org.keycloak.keycloak-services-999.0.0-SNAPSHOT.jar /opt/keycloak/lib/lib/main/
