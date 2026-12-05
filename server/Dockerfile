# The server's image: the jar is built outside (./gradlew :server:bootJar, see scripts/server-up.ps1), so the image stays small and the build uses the Gradle cache.
FROM eclipse-temurin:25-jre
WORKDIR /app
COPY build/libs/server.jar app.jar
EXPOSE 8080
# The folder of course files; a named volume mounted here takes its owner from the image.
RUN mkdir -p /data/files && chown 1000 /data/files
ENV POLYLINGY_FILES_DIR=/data/files
# A small heap and a single cheap collector: measured at 170 MB resident when idle, against 400 MB with the defaults on a big machine. Override with JAVA_TOOL_OPTIONS.
ENV JAVA_TOOL_OPTIONS="-Xms32m -Xmx192m -XX:MaxMetaspaceSize=96m -XX:+UseSerialGC -XX:TieredStopAtLevel=1 -Xss512k -XX:ReservedCodeCacheSize=32m"
USER 1000
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
