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
RUN mvn clean package -pl web --also-make -DskipTests

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /app/web/target/web-1.0-SNAPSHOT.jar app.jar
ENTRYPOINT ["java", "-jar", "app.jar"]