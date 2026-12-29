# Backend image (used by Render and by the optional "full" docker compose profile).
# Tests are not run here: they need Docker (Testcontainers) and run with .\mvnw.cmd verify instead.

# ---------------------------------------------------------------------
# Stage 1: build the jar with the Maven wrapper
# ---------------------------------------------------------------------
FROM eclipse-temurin:21-jdk AS build
WORKDIR /workspace

# Copy only the build descriptors first so the dependency layer is reused
# until pom.xml or the wrapper change
COPY mvnw pom.xml ./
COPY .mvn .mvn
RUN chmod +x mvnw && ./mvnw -B -q dependency:go-offline

COPY src src
RUN ./mvnw -B -q -DskipTests package \
    && java -Djarmode=tools -jar target/backend-*.jar extract --layers --launcher --destination extracted

# ---------------------------------------------------------------------
# Stage 2: runtime image (JRE only, non-root user)
# ---------------------------------------------------------------------
FROM eclipse-temurin:21-jre
WORKDIR /app

RUN groupadd --system spring && useradd --system --gid spring --no-create-home spring

# One layer per Spring Boot layer: dependencies change far less often than application code
COPY --from=build --chown=spring:spring /workspace/extracted/dependencies/ ./
COPY --from=build --chown=spring:spring /workspace/extracted/spring-boot-loader/ ./
COPY --from=build --chown=spring:spring /workspace/extracted/snapshot-dependencies/ ./
COPY --from=build --chown=spring:spring /workspace/extracted/application/ ./

USER spring

# Render injects PORT; application.yml maps it to server.port (default 8080).
# Memory (TEC-20, measured in docs/deployment/render.md): outside the heap the JVM takes about 260 MB, so in the 512 MB
# of Render the heap is capped at 37.5 % (192 MB, what a 48 MB exam image needs) to leave room for the native memory
# of the image decoders; only the C1 compiler (TieredStopAtLevel=1) saves about 70 MB and halves the startup; and with
# two malloc arenas and fixed mmap and trim thresholds the native memory of an image goes back after decoding it.
ENV PORT=8080 \
    SPRING_PROFILES_ACTIVE=prod \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=37.5 -XX:TieredStopAtLevel=1 -XX:+ExitOnOutOfMemoryError" \
    MALLOC_ARENA_MAX=2 \
    MALLOC_MMAP_THRESHOLD_=131072 \
    MALLOC_TRIM_THRESHOLD_=131072
EXPOSE 8080

HEALTHCHECK --interval=30s --timeout=5s --start-period=60s --retries=3 \
    CMD curl -fsS "http://localhost:${PORT}/actuator/health" || exit 1

ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]
