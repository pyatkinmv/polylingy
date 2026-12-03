# The server's image: the jar is built outside (./gradlew :server:bootJar, see scripts/server-up.ps1), so the image stays small and the build uses the Gradle cache.
FROM eclipse-temurin:25-jre
WORKDIR /app
COPY build/libs/server.jar app.jar
EXPOSE 8080
USER 1000
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
