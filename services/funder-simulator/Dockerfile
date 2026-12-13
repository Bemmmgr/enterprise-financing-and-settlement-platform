FROM eclipse-temurin:25.0.5.1_2-jdk-noble AS build
WORKDIR /workspace
ENV GRADLE_USER_HOME=/root/.gradle
COPY gradlew settings.gradle.kts build.gradle.kts ./
COPY gradle/ gradle/
COPY backend/build.gradle.kts backend/
COPY services/funder-simulator/build.gradle.kts services/funder-simulator/
COPY services/funder-simulator/src/ services/funder-simulator/src/
RUN --mount=type=cache,id=efsp-w2-gradle,target=/root/.gradle,sharing=locked \
    ./gradlew --no-daemon :funder-simulator:bootJar

FROM eclipse-temurin:25.0.5.1_2-jre-noble
RUN if ! command -v curl >/dev/null; then \
        apt-get update && apt-get install -y --no-install-recommends curl && rm -rf /var/lib/apt/lists/*; \
    fi
WORKDIR /app
COPY --from=build /workspace/services/funder-simulator/build/libs/funder-simulator.jar app.jar
USER 10001:10001
EXPOSE 8080
HEALTHCHECK --interval=10s --timeout=5s --start-period=45s --retries=5 \
    CMD curl -fsS --max-time 3 http://127.0.0.1:8080/actuator/health | grep -Eq '"status"[[:space:]]*:[[:space:]]*"UP"'
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
