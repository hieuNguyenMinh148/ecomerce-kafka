# Build from the repository root:
#   docker build -f backend/services/shipping-service/Dockerfile -t shipping-service .
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /workspace
COPY backend/ backend/
RUN mvn -B -q -f backend/pom.xml -pl services/shipping-service -am -DskipTests package

FROM eclipse-temurin:21-jre
RUN groupadd --system app && useradd --system --gid app --no-create-home app
WORKDIR /app
COPY --from=build /workspace/backend/services/shipping-service/target/*.jar app.jar
USER app
EXPOSE 8087
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
