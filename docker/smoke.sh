#!/usr/bin/env bash
# Checks that a started Ratchet UI container works: it keeps running, its health check answers
# 200 within two minutes, and its log has a setup token (a new install is in setup mode). On a
# failure it prints the container's log. Used by the release before any image is pushed.
#
#   docker/smoke.sh <container> <host port of its actuator, 8081 inside>
set -euo pipefail

container="$1"
port="$2"
health="http://127.0.0.1:$port/actuator/health"

fail() {
  echo "$container: $*" >&2
  docker logs "$container" 2>&1 | sed -E 's/(Setup token: )[0-9A-Z-]+/\1<token>/' >&2 || true
  exit 1
}

for _ in $(seq 1 60); do
  if [ "$(docker inspect --format '{{.State.Running}}' "$container")" != true ]; then
    fail "stopped (exit code $(docker inspect --format '{{.State.ExitCode}}' "$container"))"
  fi

  if [ "$(curl -s -o /dev/null -w '%{http_code}' "$health" || true)" = 200 ]; then
    # Read whole first: grep -q stops at a match, and pipefail would fail docker logs' write.
    log="$(docker logs "$container" 2>&1)"

    if grep -q "Setup token: " <<< "$log"; then
      echo "$container: healthy, setup token printed"
      exit 0
    fi

    fail "healthy, but no setup token in its log"
  fi

  sleep 2
done

fail "no answer 200 from $health in two minutes"
