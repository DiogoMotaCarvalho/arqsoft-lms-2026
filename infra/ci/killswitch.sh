#!/bin/sh
set -eu

ENV_NAME="$1"
OUT_DIR="${2:-target/killswitch/$ENV_NAME}"

CI_DIR="$(cd "$(dirname "$0")" && pwd)"
ENV_FILE="$CI_DIR/../stack/env/$ENV_NAME.env"
PROBE_HOST="${DEPLOY_HOST:-localhost}"
PROBE_USER="${SMOKE_USER:-maria@gmail.com}"
PROBE_PASSWORD="${SMOKE_PASSWORD:-Mariaroberta!123}"
PROBE_ISBN="${SMOKE_ISBN:-9789720706386}"
FLAG=books.summary
K6_IMAGE="grafana/k6:0.54.0@sha256:1f40432b1cbe7234e977f96c362c9bc550a2d2b583d014dd8669fe40d3e9e755"
CONTAINER="k6-killswitch-$ENV_NAME-$$"

WORK_DIR="$(mktemp -d)"
trap 'rm -rf "$WORK_DIR"; docker rm -f "$CONTAINER" > /dev/null 2>&1 || true' EXIT

if [ -f "$ENV_FILE" ]; then
  . "$ENV_FILE"
else
  echo "Unknown environment $ENV_NAME: $ENV_FILE does not exist"
  exit 1
fi

BOOKS_URL="http://$PROBE_HOST:$BOOKS_PORT"
USERS_URL="http://$PROBE_HOST:$USERS_PORT"

login() {
  curl -sS --max-time 10 -o /dev/null -D "$WORK_DIR/login.headers" \
    -X POST -H 'Content-Type: application/json' \
    -d "{\"username\":\"$PROBE_USER\",\"password\":\"$PROBE_PASSWORD\"}" \
    "$USERS_URL/api/public/login"
  sed -n 's/^[Aa]uthorization: *//p' "$WORK_DIR/login.headers" | tr -d '\r' > "$WORK_DIR/token"
}

summary_status() {
  curl -sS --max-time 10 -o /dev/null -w '%{http_code}' \
    -H "Authorization: Bearer $(cat "$WORK_DIR/token")" "$BOOKS_URL/api/books/$PROBE_ISBN/summary"
}

now_ms() {
  date -u +%s%N | cut -c1-13
}

start_probe() {
  docker create --name "$CONTAINER" --network host \
    -e BOOKS_URL="${PROBE_BOOKS_URL:-$BOOKS_URL}" -e ISBN="$PROBE_ISBN" -e TOKEN="$(cat "$WORK_DIR/token")" \
    -e MAX_SECONDS="${MAX_SECONDS:-60}" \
    "$K6_IMAGE" run -q /tmp/killswitch-probe.js > /dev/null
  docker cp "$CI_DIR/killswitch-probe.js" "$CONTAINER:/tmp/killswitch-probe.js" > /dev/null
  docker start -a "$CONTAINER" > "$OUT_DIR/probe.log" 2>&1 &
  PROBE_PID=$!
}

report() {
  docker cp "$CONTAINER:/tmp/probe.json" "$OUT_DIR/probe.json" > /dev/null
  FIRST_404_MS="$(jq -r '.first404Ms // empty' "$OUT_DIR/probe.json")"
  {
    echo "environment: $ENV_NAME"
    echo "flag: $FLAG"
    echo "off sent at (epoch ms): $OFF_MS"
    echo "first 404 at (epoch ms): ${FIRST_404_MS:-none}"
    echo "probe: $(cat "$OUT_DIR/probe.json")"
  } > "$OUT_DIR/killswitch.txt"
  if [ -n "$FIRST_404_MS" ]; then
    echo "kill switch time (ms): $((FIRST_404_MS - OFF_MS))" >> "$OUT_DIR/killswitch.txt"
    cat "$OUT_DIR/killswitch.txt"
  else
    cat "$OUT_DIR/killswitch.txt"
    echo "The endpoint did not return 404 within ${MAX_SECONDS:-60}s"
    return 1
  fi
}

mkdir -p "$OUT_DIR"
if [ -n "${PROBE_TOKEN:-}" ]; then
  printf '%s' "$PROBE_TOKEN" > "$WORK_DIR/token"
else
  login
fi
BEFORE="$(summary_status)"
if [ "$BEFORE" = "200" ]; then
  start_probe
  sleep 3
  OFF_MS="$(now_ms)"
  FLAGS_LOG="$OUT_DIR/flags.log" sh "$CI_DIR/flags.sh" "$ENV_NAME" off "$FLAG"
  wait "$PROBE_PID" || true
  report
else
  echo "GET $BOOKS_URL/api/books/$PROBE_ISBN/summary returned $BEFORE: turn $FLAG on before the kill-switch test"
  exit 1
fi
