FROM eclipse-temurin:17-jdk-noble AS build
WORKDIR /src
COPY . .
# the tests run in CI
RUN ./mvnw -B -q package -DskipTests

FROM eclipse-temurin:17-jre-noble
RUN useradd --system validator
USER validator
COPY --from=build /src/target/fhir-isik-mii-validator-0.1.0.jar /app/app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
