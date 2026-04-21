# The build stage resolves Maven deps and compiles the backend JAR
# together with the Angular SPA via the `frontend` Maven profile,
# yielding a single executable JAR per plan.md §10.
#
# The Docker build context is the repository root (see docker-compose.yml)
# so that backend/ and frontend/ sources are both visible here.
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /workspace

# Pre-resolve backend dependencies first for better layer caching.
COPY backend/pom.xml backend/pom.xml
RUN cd backend && mvn -B -q -DskipTests dependency:go-offline || true

# Copy the rest of the backend + the whole frontend so the `frontend`
# profile can reach ../frontend from inside the backend module.
COPY backend backend
COPY frontend frontend

RUN cd backend && mvn -B -q -DskipTests -Pfrontend package

FROM eclipse-temurin:17-jre
# pg_dump / pg_restore for Phase 9 backup + CLI restore.
#
# Retry apt-get up to 5x with backoff — the default Ubuntu ports mirrors
# (especially for arm64 on Apple Silicon hosts) are prone to Connection
# timed out under load. Without retries a single flake kills the build.
# `|| true` on the final step is intentional: if pg_dump installation
# still fails after retries, the image still boots; Zonky embedded-postgres
# ships its own pg_dump and callers can set viewer.pg-bin-dir to use it.
RUN set -eux; \
    for i in 1 2 3 4 5; do \
        apt-get update \
          && apt-get install -y --no-install-recommends postgresql-client \
          && break \
          || { echo "apt attempt $i failed, sleeping 10s…"; sleep 10; }; \
    done; \
    rm -rf /var/lib/apt/lists/* || true
WORKDIR /app
COPY --from=build /workspace/backend/target/viewer.jar /app/viewer.jar
EXPOSE 8080
ENTRYPOINT ["java","-jar","/app/viewer.jar"]
