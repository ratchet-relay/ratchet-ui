# syntax=docker/dockerfile:1
#
# The Ratchet UI images, built from the jar of `./mvnw package` (no Maven inside Docker):
#
#   docker build --target local  -t ratchet-ui:local  .   everything in one container, PostgreSQL
#                                                         included: for trying the UI on your own
#                                                         machine, never for production
#   docker build --target server -t ratchet-ui:server .   the UI alone: the database and the master
#                                                         key come from the environment
#
# Releases build both from a version tag (.github/workflows/release.yml).

ARG JAVA_IMAGE=eclipse-temurin:25-jre-noble

# The UI and the user it runs as, shared by both images.
FROM ${JAVA_IMAGE} AS runtime
RUN groupadd --system --gid 10001 ratchet \
  && useradd --system --uid 10001 --gid ratchet --home-dir /nonexistent --no-create-home \
    --shell /usr/sbin/nologin ratchet \
  && mkdir -m 0755 /opt/ratchet-ui
# Into a folder made above: COPY --chmod would give a folder it makes the file's mode.
COPY --chmod=0444 ratchet-ui-backend/target/ratchet-ui-backend-*.jar /opt/ratchet-ui/ratchet-ui.jar
LABEL org.opencontainers.image.title="Ratchet UI" \
  org.opencontainers.image.source="https://github.com/ratchet-relay/ratchet-ui" \
  org.opencontainers.image.licenses="AGPL-3.0-only"
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75"
# 8080: the UI. 8081: the actuator (health), for a private network only.
EXPOSE 8080 8081

# Everything in one container: PostgreSQL, a master key made at the first start, the UI on plain
# HTTP. Data in the volume /var/lib/ratchet-ui (docker/entrypoint.sh).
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
COPY --chmod=0555 docker/entrypoint.sh /opt/ratchet-ui/entrypoint.sh
USER ratchet
VOLUME /var/lib/ratchet-ui
# Plain HTTP on localhost: the wizard's TLS step is preset.
ENV RATCHET_UI_PUBLIC_URL=http://localhost:8080 RATCHET_UI_TLS_ENABLED=false
ENTRYPOINT ["/usr/bin/tini", "--", "/opt/ratchet-ui/entrypoint.sh"]

# The UI alone, for production: the TLS certificate, the database and the master key come from
# variables the platform injects (each secret as its value or file:/absolute/path), under the
# default names (RATCHET_UI_TLS_CERTIFICATE, RATCHET_UI_TLS_KEY, RATCHET_UI_DB_URL,
# RATCHET_UI_DB_USERNAME, RATCHET_UI_DB_PASSWORD, RATCHET_UI_MASTER_KEY; or
# RATCHET_UI_TLS_ENABLED=false behind a proxy that ends TLS) or under
# names given to the setup wizard, whose ratchet-ui.yml goes in a mounted folder named by
# SPRING_CONFIG_ADDITIONAL_LOCATION (the image's own folder is read-only to the UI; README
# "Configuration"). The last stage, so a plain `docker build .` makes this one.
FROM runtime AS server
USER ratchet
ENTRYPOINT ["java", "-jar", "/opt/ratchet-ui/ratchet-ui.jar"]
