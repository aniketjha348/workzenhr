# WorkZenHR backend (Spring Boot)
# The builder stage runs on the BUILD platform (native x86 under CI) because a
# JAR is architecture-independent; only the runtime stage is the target
# platform. This keeps ARM64 image builds as fast as x86 instead of emulating
# Maven under QEMU.
FROM --platform=$BUILDPLATFORM maven:3.10.2-eclipse-temurin-27 AS builder
WORKDIR /app
COPY pom.xml ./
RUN mvn -q dependency:go-offline
COPY src ./src
RUN mvn -q package -DskipTests

FROM eclipse-temurin:25-jre-alpine
WORKDIR /app
# Non-root runtime: the app only needs its jar plus a writable document dir.
RUN apk upgrade --no-cache \
    && addgroup -S app && adduser -S -G app app \
    && mkdir -p /data/documents && chown -R app:app /data /app
COPY --from=builder /app/target/*.jar app.jar
RUN chown app:app /app/app.jar
USER app
ENV JAVA_TOOL_OPTIONS="-Dworkzenhr.documents.storage-dir=/data/documents -XX:MaxRAMPercentage=75"
# 8080 = application; 8081 = management (health probes). The compose service
# publishes 8081 on loopback only — it is never proxied by Caddy.
EXPOSE 8080 8081
ENTRYPOINT ["java", "-jar", "app.jar"]
