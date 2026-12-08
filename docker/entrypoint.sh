#!/usr/bin/env bash
# The local image's start: PostgreSQL, a test mail server and the UI in one container, for trying
# the UI on your own machine. Never for production: the master key is kept in the same volume as the database it
# protects.
#
# Everything lives in the volume /var/lib/ratchet-ui. At the first start it makes the master key,
# a database password and a PostgreSQL cluster there; later starts reuse them. PostgreSQL listens on
# 127.0.0.1 inside the container only. On docker stop, the UI stops first, then PostgreSQL.
set -euo pipefail
umask 077

data=/var/lib/ratchet-ui
pgdata="$data/postgres"
pgbin=/opt/postgresql
master_key="$data/master-key"
db_password="$data/db-password"
jar=/opt/ratchet-ui/ratchet-ui.jar

say() {
  echo "ratchet-ui-local: $*" >&2
}

if [ ! -w "$data" ]; then
  say "cannot write to $data: mount a named volume there (docker run -v ratchet-ui:$data ...)"
  exit 1
fi

# A secret made once, written whole or not at all, readable by this user only.
make_secret() {
  local file="$1" bytes="$2"

  if [ ! -s "$file" ]; then
    head -c "$bytes" /dev/urandom | base64 | tr -d '\n+/=' > "$file.new"
    chmod 0400 "$file.new"
    mv "$file.new" "$file"
    say "made $file"
  fi
}

make_secret "$db_password" 24

# The master key is base64 of 32 bytes, padding included.
if [ ! -s "$master_key" ]; then
  head -c 32 /dev/urandom | base64 > "$master_key.new"
  chmod 0400 "$master_key.new"
  mv "$master_key.new" "$master_key"
  say "made the master key $master_key"
fi

installed_major="$("$pgbin/postgres" --version | sed -E 's/.* ([0-9]+)(\.[0-9]+)*.*/\1/')"

# The cluster is made in a side directory and moved in whole, so an interrupted first start leaves
# nothing half made.
if [ ! -f "$pgdata/PG_VERSION" ]; then
  rm -rf "$pgdata.new"
  "$pgbin/initdb" --pgdata="$pgdata.new" --username=ratchet_ui --pwfile="$db_password" \
    --auth=scram-sha-256 --encoding=UTF8 --locale=C.UTF-8 > "$data/initdb.log"
  mv "$pgdata.new" "$pgdata"
  say "made a PostgreSQL $installed_major cluster in $pgdata"
fi

data_major="$(cat "$pgdata/PG_VERSION")"

if [ "$data_major" != "$installed_major" ]; then
  say "the volume holds a PostgreSQL $data_major database, this image has PostgreSQL" \
    "$installed_major; run the image the volume was made with, or start over with a new volume"
  exit 1
fi

"$pgbin/pg_ctl" --pgdata="$pgdata" --log="$data/postgres.log" --wait --timeout=60 \
  -o "-c listen_addresses=127.0.0.1 -c port=5432 -c unix_socket_directories=/tmp" start > /dev/null

stop_postgres() {
  "$pgbin/pg_ctl" --pgdata="$pgdata" --mode=fast --wait stop > /dev/null || true
}

PGPASSWORD="$(cat "$db_password")"
export PGPASSWORD
exists="$("$pgbin/psql" --host=127.0.0.1 --username=ratchet_ui --dbname=postgres --tuples-only \
  --no-align --command="SELECT 1 FROM pg_database WHERE datname = 'ratchet_ui'")"

if [ "$exists" != "1" ]; then
  "$pgbin/createdb" --host=127.0.0.1 --username=ratchet_ui ratchet_ui
fi

unset PGPASSWORD

# The config file, written at every start: plain HTTP (RATCHET_UI_PLAIN_HTTP, set by this image) on
# 8080, and the variables below under the default names.
export RATCHET_UI_DB_URL=jdbc:postgresql://127.0.0.1:5432/ratchet_ui
export RATCHET_UI_DB_USERNAME=ratchet_ui
export RATCHET_UI_DB_PASSWORD="file:$db_password"
export RATCHET_UI_MASTER_KEY="file:$master_key"
config="$data/ratchet-ui.yml"
cat > "$config" <<YAML
server:
  port: 8080
ratchet:
  ui:
    public-url: $RATCHET_UI_PUBLIC_URL
    db:
      url: \${RATCHET_UI_DB_URL}
      username: \${RATCHET_UI_DB_USERNAME}
      password: \${RATCHET_UI_DB_PASSWORD}
    master-key: \${RATCHET_UI_MASTER_KEY}
YAML
export SPRING_CONFIG_ADDITIONAL_LOCATION="file:$config"

# A test mail server (Mailpit): it keeps every mail the UI sends, in memory, and shows them at
# http://localhost:8025 (published with -p 8025:8025). In the Email step: host 127.0.0.1, port
# 1025, security none; any user name and password, or none.
/usr/local/bin/mailpit --smtp 127.0.0.1:1025 --listen 0.0.0.0:8025 --smtp-auth-accept-any \
  --smtp-auth-allow-insecure --disable-version-check > "$data/mailpit.log" 2>&1 &
mailpit=$!

stop_mailpit() {
  kill -TERM "$mailpit" 2> /dev/null || true
  wait "$mailpit" 2> /dev/null || true
}

say "FOR LOCAL USE ONLY: the master key is kept next to the database it protects. For"
say "production, use the server image with the database and the master key from your platform."
say "Open $RATCHET_UI_PUBLIC_URL and enter the setup token printed below."
say "Mail: in the Email step use host 127.0.0.1, port 1025, security none; read it at"
say "http://localhost:8025 (publish it with -p 8025:8025)."

java -jar "$jar" "$@" &
ui=$!
stopping=0
trap 'stopping=1; kill -TERM "$ui" 2> /dev/null || true' TERM INT

# wait returns early when a signal runs the trap: wait again until the UI has ended.
status=0
wait "$ui" || status=$?

while kill -0 "$ui" 2> /dev/null; do
  status=0
  wait "$ui" || status=$?
done

stop_mailpit
stop_postgres

if [ "$stopping" = "1" ]; then
  exit 0
fi

exit "$status"
