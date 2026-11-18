FROM eclipse-temurin:21-jdk-jammy AS builder
WORKDIR /workspace

COPY gradlew build.gradle settings.gradle ./
COPY gradle ./gradle
COPY src ./src
RUN chmod +x gradlew && ./gradlew bootJar --no-daemon

FROM eclipse-temurin:21-jre-jammy
WORKDIR /app

RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --system jogakbo \
    && useradd --system --gid jogakbo --create-home jogakbo \
    && install -d -o jogakbo -g jogakbo /app/uploads
COPY --from=builder /workspace/build/libs/*.jar /app/app.jar

USER jogakbo
EXPOSE 8080
HEALTHCHECK --interval=5s --timeout=4s --start-period=45s --retries=5 \
    CMD curl --fail --silent --show-error --max-time 3 --output /dev/null "http://127.0.0.1:${SERVER_PORT:-8080}/actuator/health/readiness" || exit 1
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
