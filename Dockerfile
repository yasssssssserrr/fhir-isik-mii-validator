FROM eclipse-temurin:25-jdk-noble AS build
WORKDIR /src
COPY . .
# the tests run in CI
RUN ./mvnw -B -q package -DskipTests

FROM eclipse-temurin:25-jre-noble
LABEL org.opencontainers.image.source="https://github.com/yasssssssserrr/fhir-isik-mii-validator" \
      org.opencontainers.image.licenses="MIT"
RUN useradd --system validator
USER validator
COPY --from=build /src/target/fhir-isik-mii-validator-*.jar /app/app.jar
EXPOSE 8080
# all FHIR packages are held in memory (about 1.5 GB of heap); the default 25% of the container would be too little
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/app.jar"]
