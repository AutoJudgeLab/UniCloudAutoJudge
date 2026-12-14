# syntax=docker/dockerfile:1
# Judge worker image. Student code never runs in THIS container: the worker starts a separate,
# locked-down sibling container per compile/run through the host Docker daemon.
#
# Security trade-off (see docs/security/worker-host-hardening.md): mounting /var/run/docker.sock
# gives this container root-equivalent access to its host. Run it only on a dedicated worker VM
# that holds no database/API secrets, or prefer the systemd units in infrastructure/systemd.
FROM maven:3.10.0-eclipse-temurin-27 AS build
WORKDIR /build
COPY pom.xml ./
COPY modules ./modules
COPY services ./services
RUN --mount=type=cache,target=/root/.m2 mvn -B -pl services/judge-worker -am package -DskipTests

FROM eclipse-temurin:25-jre-noble
ARG DOCKER_CLI_VERSION=28.5.1
RUN apt-get update && apt-get install -y --no-install-recommends ca-certificates curl \
    && arch="$(uname -m)" \
    && curl -fsSL "https://download.docker.com/linux/static/stable/${arch}/docker-${DOCKER_CLI_VERSION}.tgz" \
       | tar -xz -C /usr/local/bin --strip-components=1 docker/docker \
    && apt-get purge -y curl && apt-get autoremove -y && rm -rf /var/lib/apt/lists/* \
    && groupadd --gid 65532 judge-worker && useradd --uid 65532 --gid 65532 --no-create-home --shell /usr/sbin/nologin judge-worker
WORKDIR /app
COPY --from=build --chown=65532:65532 /build/services/judge-worker/target/judge-worker-*-exec.jar /app/judge-worker.jar
# The workspace must have the same absolute path inside this container and on the host,
# because the sibling sandbox containers bind-mount it by host path.
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=60 -XX:+ExitOnOutOfMemoryError -Djava.io.tmpdir=/var/lib/judge-work"
USER 65532:65532
ENTRYPOINT ["java", "-jar", "/app/judge-worker.jar"]
