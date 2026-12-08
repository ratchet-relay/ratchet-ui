# syntax=docker/dockerfile:1
#
# The Ratchet UI images, built from the jar of `./mvnw package` (no Maven inside Docker):
#
#   docker build --target local  -t ratchet-ui:local  .   everything in one container, PostgreSQL
#                                                         included: for trying the UI on your own
#                                                         machine, never for production
#   docker build --target server -t ratchet-ui:server .   the UI alone, on HTTPS: the operator's
#                                                         config file names the certificate, the
#                                                         database and the master key
#
# Releases build both from a version tag (.github/workflows/release.yml).

ARG JAVA_IMAGE=eclipse-temurin:25-jre-noble
ARG TARGETARCH

# Mailpit (MIT), the local image's test mail server, pinned by version and checksum per
# architecture: https://github.com/axllent/mailpit
FROM scratch AS mailpit-amd64
ADD --checksum=sha256:018fb5d931f8d3725ea46839622fcb89ab2440a104186c7f410a74ada04895cc \
  https://github.com/axllent/mailpit/releases/download/v1.34.1/mailpit-linux-amd64.tar.gz \
  /mailpit.tar.gz

FROM scratch AS mailpit-arm64
ADD --checksum=sha256:0561a0dd94fa42836854c10eaadce02d176e8ff0cbfb556243d92ccc5dbf473b \
  https://github.com/axllent/mailpit/releases/download/v1.34.1/mailpit-linux-arm64.tar.gz \
  /mailpit.tar.gz

FROM mailpit-${TARGETARCH} AS mailpit

# The UI and the user it runs as, shared by both images.
FROM ${JAVA_IMAGE} AS runtime
RUN groupadd --system --gid 10001 ratchet \
  && useradd --system --uid 10001 --gid ratchet --home-dir /nonexistent --no-create-home \
    --shell /usr/sbin/nologin ratchet \
  && mkdir -m 0755 /opt/ratchet-ui
# Into a folder made above: COPY --chmod would give a folder it makes the file's mode.
COPY --chmod=0444 ratchet-ui-backend/target/ratchet-ui-backend-*.jar /opt/ratchet-ui/ratchet-ui.jar
COPY --chmod=0444 ratchet-ui.example.yml /opt/ratchet-ui/ratchet-ui.example.yml
LABEL org.opencontainers.image.title="Ratchet UI" \
  org.opencontainers.image.source="https://github.com/ratchet-relay/ratchet-ui" \
  org.opencontainers.image.licenses="AGPL-3.0-only"
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75"

# Everything in one container: PostgreSQL, a master key made at the first start, a test mail server
# (Mailpit), the UI. Data in the volume /var/lib/ratchet-ui (docker/entrypoint.sh).
FROM runtime AS local
# The package would make a database cluster of its own at install: the entrypoint makes one in the
# volume instead.
RUN mkdir -p /etc/postgresql-common \
  && echo "create_main_cluster = false" > /etc/postgresql-common/createcluster.conf \
  && apt-get update \
  && apt-get install -y --no-install-recommends postgresql tini \
  && rm -rf /var/lib/apt/lists/* \
  && ln -s "$(ls -d /usr/lib/postgresql/*/bin)" /opt/postgresql \
  && mkdir -p /var/lib/ratchet-ui \
  && chown ratchet:ratchet /var/lib/ratchet-ui \
  && chmod 0700 /var/lib/ratchet-ui
RUN --mount=type=bind,from=mailpit,target=/mnt/mailpit \
  mkdir -p /usr/share/doc/mailpit \
  && tar -xzf /mnt/mailpit/mailpit.tar.gz -C /usr/local/bin mailpit \
  && tar -xzf /mnt/mailpit/mailpit.tar.gz -C /usr/share/doc/mailpit LICENSE \
  && chmod 0755 /usr/local/bin/mailpit \
  && chmod 0644 /usr/share/doc/mailpit/LICENSE
COPY --chmod=0555 docker/entrypoint.sh /opt/ratchet-ui/entrypoint.sh
USER ratchet
VOLUME /var/lib/ratchet-ui
# Plain HTTP on 8080, in this image only: it writes its own config file (docker/entrypoint.sh).
ENV RATCHET_UI_PUBLIC_URL=http://localhost:8080 RATCHET_UI_PLAIN_HTTP=true
# 8080: the UI. 8081: the actuator (health), for a private network only. 8025: the test mail
# server's inbox (Mailpit), where the setup's test code and every mail the UI sends arrive.
EXPOSE 8080 8081 8025
ENTRYPOINT ["/usr/bin/tini", "--", "/opt/ratchet-ui/entrypoint.sh"]

# The UI alone, for production, on HTTPS: mount the operator's ratchet-ui.yml (from
# /opt/ratchet-ui/ratchet-ui.example.yml) and name it in SPRING_CONFIG_ADDITIONAL_LOCATION; it
# names the variables the platform injects (each secret as its value or file:/absolute/path) for
# the TLS certificate and key, the database and the master key (README "Configuration"). The last
# stage, so a plain `docker build .` makes this one.
FROM runtime AS server
USER ratchet
# 8443: the UI, on HTTPS. 8081: the actuator (health), plain HTTP, for a private network only.
EXPOSE 8443 8081
ENTRYPOINT ["java", "-jar", "/opt/ratchet-ui/ratchet-ui.jar"]
