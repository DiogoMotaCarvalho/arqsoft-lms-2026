#!/bin/sh
set -eu

ENV_NAME="$1"
OUT_DIR="${2:-target/beta/$ENV_NAME}"

CI_DIR="$(cd "$(dirname "$0")" && pwd)"
ENV_FILE="$CI_DIR/../stack/env/$ENV_NAME.env"
PROBE_HOST="${DEPLOY_HOST:-localhost}"
BETA_USER="${BETA_USER:-maria@gmail.com}"
BETA_PASSWORD="${BETA_PASSWORD:-Mariaroberta!123}"
REST_USER="${REST_USER:-manuel@gmail.com}"
REST_PASSWORD="${REST_PASSWORD:-Manuelino123!}"
PROBE_ISBN="${SMOKE_ISBN:-9789720706386}"
FLAG=books.summary
K6_IMAGE="grafana/k6:0.54.0@sha256:1f40432b1cbe7234e977f96c362c9bc550a2d2b583d014dd8669fe40d3e9e755"
CONTAINER="k6-beta-$ENV_NAME-$$"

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
  curl -sS --max-time 10 -o /dev/null -D "$WORK_DIR/$1.headers" \
    -X POST -H 'Content-Type: application/json' \
    -d "{\"username\":\"$2\",\"password\":\"$3\"}" \
    "$USERS_URL/api/public/login"
  sed -n 's/^[Aa]uthorization: *//p' "$WORK_DIR/$1.headers" | tr -d '\r' > "$WORK_DIR/$1.token"
}

token() {
  if [ -n "$2" ]; then
    printf '%s' "$2" > "$WORK_DIR/$1.token"
  else
    login "$1" "$3" "$4"
  fi
}

summary_status() {
  curl -sS --max-time 10 -o /dev/null -w '%{http_code}' \
    -H "Authorization: Bearer $(cat "$WORK_DIR/$1.token")" "$BOOKS_URL/api/books/$PROBE_ISBN/summary"
}

inclusion() {
  {
    echo "beta list (infra/ci/flags/$FLAG.beta): $(paste -sd ',' - < "$CI_DIR/flags/$FLAG.beta")"
    echo "flag state: $(sh "$CI_DIR/flags.sh" "$ENV_NAME" state "$FLAG")"
    echo "$(date -u +%H:%M:%S) GET summary as beta user $BETA_USER -> $(summary_status beta)"
    echo "$(date -u +%H:%M:%S) GET summary as other user $REST_USER -> $(summary_status rest)"
  } | tee "$OUT_DIR/inclusion.txt"
}

load() {
  docker create --name "$CONTAINER" --network host \
    -e BOOKS_URL="${PROBE_BOOKS_URL:-$BOOKS_URL}" -e ISBN="$PROBE_ISBN" \
    -e BETA_TOKEN="$(cat "$WORK_DIR/beta.token")" -e REST_TOKEN="$(cat "$WORK_DIR/rest.token")" \
    -e DURATION="${BETA_DURATION:-60s}" -e VUS="${BETA_VUS:-2}" \
    "$K6_IMAGE" run -q /tmp/beta-probe.js > /dev/null
  docker cp "$CI_DIR/beta-probe.js" "$CONTAINER:/tmp/beta-probe.js" > /dev/null
  K6_STATUS=0
  docker start -a "$CONTAINER" > "$OUT_DIR/k6.log" 2>&1 || K6_STATUS=$?
  docker cp "$CONTAINER:/tmp/beta.json" "$OUT_DIR/beta.json" > /dev/null
  cat "$OUT_DIR/beta.json"
  return "$K6_STATUS"
}

mkdir -p "$OUT_DIR"
token beta "${BETA_TOKEN:-}" "$BETA_USER" "$BETA_PASSWORD"
token rest "${REST_TOKEN:-}" "$REST_USER" "$REST_PASSWORD"
FLAGS_LOG="$OUT_DIR/flags.log" sh "$CI_DIR/flags.sh" "$ENV_NAME" beta "$FLAG"
sleep "${REFRESH_WAIT_SECONDS:-7}"
inclusion
if grep -q "beta user .* -> 200" "$OUT_DIR/inclusion.txt" && grep -q "other user .* -> 404" "$OUT_DIR/inclusion.txt"; then
  load
else
  echo "Inclusion check failed: the beta user must get 200 and the other user 404"
  exit 1
fi
