FROM eclipse-temurin:21-jdk-jammy AS builder
WORKDIR /workspace

COPY gradlew build.gradle settings.gradle ./
COPY gradle ./gradle
COPY src ./src
RUN chmod +x gradlew && ./gradlew bootJar --no-daemon

FROM eclipse-temurin:21-jre-jammy
WORKDIR /app

RUN groupadd --system jogakbo \
    && useradd --system --gid jogakbo --create-home jogakbo \
    && install -d -o jogakbo -g jogakbo /app/uploads
COPY --from=builder /workspace/build/libs/*.jar /app/app.jar

USER jogakbo
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
