# Dockerfile único para los cuatro microservicios ejecutables (incluido el gateway).
# El módulo (carpeta) se elige con el argumento MODULO (ver docker-compose.backend.yml):
#   docker build --build-arg MODULO=api -t biblioteca-api .
#
# La compilación se hace desde la raíz porque el proyecto es multi-módulo:
# -am incluye el módulo common automáticamente.

ARG MAVEN_IMAGE=maven:3.9-eclipse-temurin-21
FROM ${MAVEN_IMAGE} AS build

WORKDIR /workspace

# Copiar primero los POM aprovecha la caché de dependencias (la imagen
# Maven ya trae mvn, así que no hace falta descargar el wrapper).
COPY pom.xml ./
COPY common/pom.xml common/
COPY api/pom.xml api/
COPY admin-kafka/pom.xml admin-kafka/
COPY admin-rabbit/pom.xml admin-rabbit/
COPY gateway/pom.xml gateway/

# Ahora sí entra el código (target/ y .env quedan fuera por .dockerignore).
COPY . .

ARG MODULO=api
# La caché de ~/.m2 se conserva entre builds (BuildKit): las dependencias se
# descargan una sola vez y los builds siguientes solo compilan.
RUN --mount=type=cache,target=/root/.m2 mvn -B -ntp -pl ${MODULO} -am -DskipTests package

FROM eclipse-temurin:21-jre-jammy

ARG MODULO=api
# Spring Boot deja un único *-SNAPSHOT.jar ejecutable (el .jar.original no coincide).
COPY --from=build /workspace/${MODULO}/target/*-SNAPSHOT.jar /app/app.jar

WORKDIR /app
EXPOSE 8080 8081 8082 8090

ENTRYPOINT ["java", "-jar", "/app/app.jar"]
