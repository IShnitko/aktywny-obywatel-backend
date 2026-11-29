# =============================================================================
# Backend: Maven build -> warstwowo rozpakowany fat-jar (jarmode=tools) ->
# JRE alpine, non-root + HEALTHCHECK (Faza 6).
#
# Warstwy: dependencies / spring-boot-loader / snapshot-dependencies / application
# pozwalają dockerowi cache'ować zależności niezależnie od zmian w kodzie.
# =============================================================================
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml .
COPY common/pom.xml common/
COPY community/pom.xml community/
COPY events/pom.xml events/
COPY complaints/pom.xml complaints/
COPY users/pom.xml users/
COPY routing/pom.xml routing/
COPY notifications/pom.xml notifications/
COPY analytics/pom.xml analytics/
COPY gamification/pom.xml gamification/
COPY web/pom.xml web/
RUN mvn dependency:go-offline -pl web --also-make

COPY . .
RUN mvn clean package -pl web --also-make -DskipTests \
    && java -Djarmode=tools -jar web/target/web-1.0-SNAPSHOT.jar extract \
        --layers --launcher --destination /app/extracted

FROM eclipse-temurin:21-jre-alpine
WORKDIR /app

# Faza 6: aplikacja NIE działa jako root (dedykowany użytkownik, katalog domowy /app)
RUN addgroup -S spring && adduser -S spring -G spring -h /app

COPY --from=build --chown=spring:spring /app/extracted/dependencies/ ./
COPY --from=build --chown=spring:spring /app/extracted/spring-boot-loader/ ./
COPY --from=build --chown=spring:spring /app/extracted/snapshot-dependencies/ ./
COPY --from=build --chown=spring:spring /app/extracted/application/ ./

USER spring

# 8080 = HTTP, 8443 = HTTPS (TLS), 9090 = management (actuator, nieopublikowany na zewnątrz)
EXPOSE 8080 8443 9090

# Faza 6: orkiestrator zna stan kontenera (start_period = migracje Flyway przy pierwszym starcie).
# Formularz JSON (sh -c) — port management rozwijany w RUNTIME, nie przy budowie obrazu.
HEALTHCHECK --interval=30s --timeout=5s --start-period=90s --retries=5 \
  CMD ["sh", "-c", "wget -q -O /dev/null \"http://127.0.0.1:${MANAGEMENT_SERVER_PORT:-9090}/actuator/health/liveness\" || exit 1"]

ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]
