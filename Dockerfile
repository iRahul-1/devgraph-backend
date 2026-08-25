# =============================================================================
# DevGraph AI backend.
#
# Multi-stage: a JDK image builds the jar, a JRE image runs it. Only the runtime
# layer ships, which keeps the final image small and free of build tooling.
#
# CognoDB is a managed service and is deliberately NOT containerised here - the
# application connects out to it over Bolt using COGNODB_URI.
# =============================================================================

# ------------------------------------------------------------------ build ---
FROM maven:3.9-eclipse-temurin-17 AS build

WORKDIR /build

# Dependencies resolve in their own layer, so a source-only change does not
# re-download the world on every rebuild.
COPY pom.xml .
RUN mvn -B -q dependency:go-offline

COPY src ./src
RUN mvn -B -q clean package -DskipTests \
    && mv target/*.jar /build/app.jar

# ---------------------------------------------------------------- runtime ---
FROM eclipse-temurin:17-jre-alpine AS runtime

# Run unprivileged: nothing in this application needs root.
RUN addgroup -S devgraph && adduser -S -G devgraph devgraph

WORKDIR /app
COPY --from=build --chown=devgraph:devgraph /build/app.jar app.jar

USER devgraph

EXPOSE 8080

# Let the JVM size its heap from the container's cgroup limits rather than the
# host's total memory.
ENV JAVA_OPTS="-XX:MaxRAMPercentage=75 -XX:+UseContainerSupport"

# Liveness only - this endpoint does not touch CognoDB, so a database blip
# cannot make the orchestrator kill a healthy container. Use /api/health/db for
# a readiness probe.
HEALTHCHECK --interval=30s --timeout=3s --start-period=40s --retries=3 \
    CMD wget -q -O - http://localhost:8080/api/health || exit 1

ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
