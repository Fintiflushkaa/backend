FROM maven:3.9.9-eclipse-temurin-21 AS build
WORKDIR /repo/apps/integrations/calendar-integration-service
COPY contracts /repo/contracts
COPY apps/integrations/calendar-integration-service/pom.xml .
COPY apps/integrations/calendar-integration-service/src ./src
RUN mvn -B verify

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /repo/apps/integrations/calendar-integration-service/target/calendar-integration-service-0.0.1-SNAPSHOT.jar app.jar
EXPOSE 8081 9090
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
