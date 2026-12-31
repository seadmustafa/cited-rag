FROM maven:3.9-eclipse-temurin-25 AS build
WORKDIR /app
COPY pom.xml .
RUN mvn -B -q dependency:go-offline
COPY src src
# The tests need Docker themselves, so they run in CI and not here.
RUN mvn -B -q package -DskipTests

FROM eclipse-temurin:25-jre
RUN useradd --system app
USER app
COPY --from=build /app/target/cited-rag-api.jar /app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app.jar"]
