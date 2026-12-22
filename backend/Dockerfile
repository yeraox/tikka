# The packaged application (./mvnw -B package -DskipTests first). Used by load-test/compose.yaml.
FROM eclipse-temurin:25-jre
WORKDIR /app
COPY target/backend-0.0.1-SNAPSHOT.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=70", "-jar", "app.jar"]
