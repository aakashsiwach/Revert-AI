# syntax=docker/dockerfile:1.7
FROM maven:3.10.2-eclipse-temurin-27 AS build
WORKDIR /workspace
COPY pom.xml .
COPY src src
RUN --mount=type=cache,target=/root/.m2 \
    for attempt in 1 2 3; do \
      mvn -B -DskipTests package && break || { \
        if [ "$attempt" -eq 3 ]; then exit 1; fi; \
        echo "Maven dependency download failed; retry $attempt/3"; sleep $((attempt * 10)); \
      }; \
    done

FROM eclipse-temurin:21-jre
WORKDIR /app
RUN groupadd --system --gid 10001 revertai && useradd --system --uid 10001 --gid revertai --home-dir /app --no-create-home revertai
COPY --from=build --chown=revertai:revertai /workspace/target/revert-ai-0.1.0-SNAPSHOT.jar app.jar
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75.0 -XX:+ExitOnOutOfMemoryError"
USER 10001:10001
EXPOSE 8080
ENTRYPOINT ["java","-jar","/app/app.jar"]
