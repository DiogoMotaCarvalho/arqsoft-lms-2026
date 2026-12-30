#!/bin/sh
set -eu

ENV_NAME="$1"
OUT_DIR="${2:-target/ab/$ENV_NAME}"

CI_DIR="$(cd "$(dirname "$0")" && pwd)"
LOAD_DIR="$CI_DIR/../../performance/load"
ENV_FILE="$CI_DIR/../stack/env/$ENV_NAME.env"
AB_HOST="${DEPLOY_HOST:-localhost}"
FLAG=books.summary
K6_IMAGE="grafana/k6:0.54.0@sha256:1f40432b1cbe7234e977f96c362c9bc550a2d2b583d014dd8669fe40d3e9e755"
CONTAINER="k6-ab-$ENV_NAME-$$"

trap 'docker rm -f "$CONTAINER" > /dev/null 2>&1 || true' EXIT

if [ -f "$ENV_FILE" ]; then
  . "$ENV_FILE"
else
  echo "Unknown environment $ENV_NAME: $ENV_FILE does not exist"
  exit 1
fi

run_k6() {
  docker create --name "$CONTAINER" --network host \
    -e BOOKS_URL="${AB_BOOKS_URL:-http://$AB_HOST:$BOOKS_PORT}" -e USERS_URL="${AB_USERS_URL:-http://$AB_HOST:$USERS_PORT}" \
    -e SEED_PASSWORD="${SEED_PASSWORD:-}" -e USERS="${AB_USERS:-200}" -e RATE="${AB_RATE:-20}" \
    -e DURATION="${AB_DURATION:-2m}" -e ISBN="${AB_ISBN:-}" ${AB_TOKENS_FILE:+-e TOKENS_FILE=/load/tokens.json} \
    "$K6_IMAGE" run -q --summary-export /tmp/summary.json /load/ab-summary/ab.js > /dev/null
  docker cp "$LOAD_DIR/." "$CONTAINER:/load" > /dev/null
  if [ -n "${AB_TOKENS_FILE:-}" ]; then
    docker cp "$AB_TOKENS_FILE" "$CONTAINER:/load/tokens.json" > /dev/null
  fi
  docker start -a "$CONTAINER" > "$OUT_DIR/k6.log" 2>&1 || true
  docker cp "$CONTAINER:/tmp/summary.json" "$OUT_DIR/summary.json" > /dev/null
}

run_native_k6() {
  BOOKS_URL="${AB_BOOKS_URL:-http://$AB_HOST:$BOOKS_PORT}" USERS_URL="${AB_USERS_URL:-http://$AB_HOST:$USERS_PORT}" \
    SEED_PASSWORD="${SEED_PASSWORD:-}" USERS="${AB_USERS:-200}" RATE="${AB_RATE:-20}" \
    DURATION="${AB_DURATION:-2m}" ISBN="${AB_ISBN:-}" TOKENS_FILE="${AB_TOKENS_FILE:-}" \
    "$K6_BIN" run -q --summary-export "$OUT_DIR/summary.json" "$LOAD_DIR/ab-summary/ab.js" > "$OUT_DIR/k6.log" 2>&1 || true
}

metric() {
  jq -r --arg m "$1" --arg f "$2" '.metrics[$m][$f] // 0' "$OUT_DIR/summary.json"
}

report() {
  USERS_A="$(metric 'ab_users{variant:A}' count)"
  USERS_B="$(metric 'ab_users{variant:B}' count)"
  {
    echo "environment: $ENV_NAME"
    echo "flag: $FLAG"
    echo "strategy: $(sh "$CI_DIR/flags.sh" "$ENV_NAME" ab-state "$FLAG")"
    echo "users per variant: A=$USERS_A B=$USERS_B (B share $(echo "scale=3; $USERS_B / ($USERS_A + $USERS_B)" | bc))"
    echo "sticky assignment rate: $(metric ab_sticky value)"
    for VARIANT in A B; do
      echo "variant $VARIANT: requests=$(metric "ab_requests{variant:$VARIANT}" count)" \
        "avg_ms=$(metric "ab_duration{variant:$VARIANT}" avg) p95_ms=$(metric "ab_duration{variant:$VARIANT}" 'p(95)')" \
        "error_rate=$(metric "ab_errors{variant:$VARIANT}" value)" \
        "avg_payload_bytes=$(metric "ab_payload_bytes{variant:$VARIANT}" avg)"
    done
  } > "$OUT_DIR/ab.txt"
  cat "$OUT_DIR/ab.txt"
}

strip_tokens() {
  jq 'del(.setup_data)' "$OUT_DIR/summary.json" > "$OUT_DIR/summary.tmp" && mv "$OUT_DIR/summary.tmp" "$OUT_DIR/summary.json"
}

mkdir -p "$OUT_DIR"
if [ -n "${K6_BIN:-}" ]; then
  run_native_k6
else
  run_k6
fi
strip_tokens
report
