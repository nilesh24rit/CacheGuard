FROM node:22.14.0-alpine3.21 AS frontend
WORKDIR /workspace
COPY console/package.json console/pnpm-lock.yaml ./console/
COPY console/patches ./console/patches
RUN corepack enable && corepack prepare pnpm@10.4.1 --activate \
    && cd console && pnpm install --frozen-lockfile
COPY console ./console
COPY src/main/resources/static ./src/main/resources/static
RUN cd console && pnpm run build

FROM maven:3.9-eclipse-temurin-25 AS build
WORKDIR /app
COPY pom.xml .
COPY src ./src
COPY --from=frontend /workspace/src/main/resources/static ./src/main/resources/static
RUN mvn -q package

FROM eclipse-temurin:25-jre
WORKDIR /app
RUN apt-get update \
    && apt-get install --no-install-recommends -y curl \
    && rm -rf /var/lib/apt/lists/*
COPY --from=build /app/target/cacheguard-0.0.1-SNAPSHOT.jar app.jar
EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=5s --start-period=45s --retries=3 \
    CMD curl --fail --silent http://127.0.0.1:8080/api/health || exit 1
ENTRYPOINT ["java", "-jar", "app.jar"]
