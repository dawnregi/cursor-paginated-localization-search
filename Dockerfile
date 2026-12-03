# syntax=docker/dockerfile:1

# ---- 1. Build the React frontend ----
FROM node:22-alpine AS frontend
WORKDIR /build/frontend
# pnpm version comes from "packageManager" in package.json, via corepack.
ENV COREPACK_ENABLE_DOWNLOAD_PROMPT=0
RUN corepack enable
COPY frontend/package.json frontend/pnpm-lock.yaml ./
RUN pnpm install --frozen-lockfile
COPY frontend/ ./
RUN pnpm build

# ---- 2. Build the Spring Boot backend, with the frontend bundled as static resources ----
FROM maven:3.9-eclipse-temurin-21 AS backend
WORKDIR /build/backend
COPY backend/pom.xml ./
RUN mvn -q -B dependency:go-offline
COPY backend/src ./src
COPY --from=frontend /build/frontend/dist ./src/main/resources/static
# Tests run separately (see README); they need the data/ folder next to backend/.
RUN mvn -q -B -DskipTests package

# ---- 3. Runtime image ----
FROM eclipse-temurin:21-jre
RUN useradd --no-create-home --uid 10001 app
WORKDIR /app
COPY --from=backend /build/backend/target/locsearch-*.jar app.jar
USER app
ENV APP_DATA_FILE=/data/messages.jsonl
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
