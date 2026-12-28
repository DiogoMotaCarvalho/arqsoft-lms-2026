#!/bin/sh
set -eu

IMAGE_REF="$1"
ENV_FILE="$2"
OUT_DIR="$3"

mkdir -p "$OUT_DIR"
CID="$(docker run -d --env-file "$ENV_FILE" "$IMAGE_REF")"

collect() {
  docker inspect -f '{{json .State.Health}}' "$CID" > "$OUT_DIR/health.json" || true
  docker logs "$CID" > "$OUT_DIR/run-check.log" 2>&1 || true
  docker rm -f "$CID" > /dev/null
}
trap collect EXIT

STATUS=starting
TRIES=0
while [ "$STATUS" = starting ] && [ "$TRIES" -lt 30 ]; do
  sleep 5
  STATUS="$(docker inspect -f '{{.State.Health.Status}}' "$CID")"
  TRIES=$((TRIES + 1))
done
echo "Container health: $STATUS"
test "$STATUS" = healthy
