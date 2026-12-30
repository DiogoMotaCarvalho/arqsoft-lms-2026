#!/bin/sh
set -eu

ENV_NAME="$1"
FLAG="$2"
OUT_DIR="${3:-target/progressive/$ENV_NAME}"

CI_DIR="$(cd "$(dirname "$0")" && pwd)"
LOAD_DIR="$CI_DIR/../../performance/load"
ENV_FILE="$CI_DIR/../stack/env/$ENV_NAME.env"
HOST="${DEPLOY_HOST:-localhost}"
STEPS="${PROGRESSIVE_STEPS:-10 25 50 100}"
RATE="${PROGRESSIVE_RATE:-120}"
STEP_SECONDS="${PROGRESSIVE_STEP_SECONDS:-60}"
BEFORE_SECONDS="${PROGRESSIVE_BEFORE_SECONDS:-30}"
AFTER_SECONDS="${PROGRESSIVE_AFTER_SECONDS:-30}"
VERIFY_SECONDS="${PROGRESSIVE_VERIFY_SECONDS:-15}"
REFRESH_WAIT_SECONDS="${REFRESH_WAIT_SECONDS:-7}"
MIN_REQUESTS="${PROGRESSIVE_MIN_REQUESTS:-10}"
MAX_ERROR_PERCENT="${PROGRESSIVE_MAX_ERROR_PERCENT:-1}"
MAX_P95_MS="${PROGRESSIVE_MAX_P95_MS:-500}"
K6_IMAGE="grafana/k6:0.54.0@sha256:1f40432b1cbe7234e977f96c362c9bc550a2d2b583d014dd8669fe40d3e9e755"
CONTAINER="k6-progressive-$ENV_NAME-$$"

WORK_DIR="$(mktemp -d)"
trap 'if [ -n "${TRAFFIC_PID:-}" ]; then kill "$TRAFFIC_PID" 2> /dev/null || true; fi; docker rm -f "$CONTAINER" > /dev/null 2>&1 || true; rm -rf "$WORK_DIR"' EXIT

if [ -f "$ENV_FILE" ]; then
  . "$ENV_FILE"
else
  echo "Unknown environment $ENV_NAME: $ENV_FILE does not exist"
  exit 1
fi

BOOKS_URL="${PROGRESSIVE_BOOKS_URL:-http://$HOST:$BOOKS_PORT}"
USERS_URL="${PROGRESSIVE_USERS_URL:-http://$HOST:$USERS_PORT}"

event() {
  echo "$(date -u +%s) $1" >> "$OUT_DIR/events.txt"
  echo "[$(date -u +%H:%M:%S)] $1"
}

flags() {
  FLAGS_LOG="$OUT_DIR/flags.log" sh "$CI_DIR/flags.sh" "$ENV_NAME" "$@"
}

start_traffic() {
  if [ -n "${K6_BIN:-}" ]; then
    start_native_traffic
  else
    start_docker_traffic
  fi
  event "traffic started on $BOOKS_URL/api/books/{isbn}/summary at $RATE req/s"
}

start_native_traffic() {
  BOOKS_URL="$BOOKS_URL" USERS_URL="$USERS_URL" SEED_PASSWORD="${SEED_PASSWORD:-}" USERS="${PROGRESSIVE_USERS:-200}" \
    RATE="$RATE" ISBNS="${PROGRESSIVE_ISBNS:-}" TOKENS_FILE="${PROGRESSIVE_TOKENS_FILE:-}" \
    "$K6_BIN" run -q --out "csv=$WORK_DIR/traffic.csv" "$LOAD_DIR/progressive/progressive.js" > "$OUT_DIR/k6.log" 2>&1 &
  TRAFFIC_PID=$!
}

start_docker_traffic() {
  docker create --name "$CONTAINER" --network host \
    -e BOOKS_URL="$BOOKS_URL" -e USERS_URL="$USERS_URL" -e SEED_PASSWORD="${SEED_PASSWORD:-}" \
    -e USERS="${PROGRESSIVE_USERS:-200}" -e RATE="$RATE" -e ISBNS="${PROGRESSIVE_ISBNS:-}" \
    ${PROGRESSIVE_TOKENS_FILE:+-e TOKENS_FILE=/load/tokens.json} \
    "$K6_IMAGE" run -q --out csv=/tmp/traffic.csv /load/progressive/progressive.js > /dev/null
  docker cp "$LOAD_DIR/." "$CONTAINER:/load" > /dev/null
  if [ -n "${PROGRESSIVE_TOKENS_FILE:-}" ]; then
    docker cp "$PROGRESSIVE_TOKENS_FILE" "$CONTAINER:/load/tokens.json" > /dev/null
  fi
  docker start "$CONTAINER" > /dev/null
}

stop_traffic() {
  event "traffic stopped"
  if [ -n "${K6_BIN:-}" ]; then
    kill -INT "$TRAFFIC_PID" 2> /dev/null || true
    wait "$TRAFFIC_PID" || true
  else
    docker kill --signal=INT "$CONTAINER" > /dev/null 2>&1 || true
    docker wait "$CONTAINER" > /dev/null || true
    docker logs "$CONTAINER" > "$OUT_DIR/k6.log" 2>&1 || true
    docker cp "$CONTAINER:/tmp/traffic.csv" "$WORK_DIR/traffic.csv" > /dev/null
  fi
  phase_metrics | tee "$OUT_DIR/phase-metrics.txt"
  during_metrics | tee -a "$OUT_DIR/phase-metrics.txt"
  grep -E '^(metric_name|http_reqs,)' "$WORK_DIR/traffic.csv" | gzip > "$OUT_DIR/traffic-requests.csv.gz"
}

traffic_csv() {
  if [ -n "${K6_BIN:-}" ]; then
    cat "$WORK_DIR/traffic.csv"
  else
    docker cp "$CONTAINER:/tmp/traffic.csv" - | tar -xO
  fi
}

window_metrics() {
  traffic_csv > "$WORK_DIR/window.csv"
  sh "$CI_DIR/progressive-metrics.sh" "$WORK_DIR/window.csv" "$1" "$2"
}

phase_metrics() {
  END="$(date -u +%s)"
  grep ' phase ' "$OUT_DIR/events.txt" | awk -v end="$END" '
    {
      start[NR] = $1
      name[NR] = $3
    }
    END {
      for (i = 1; i <= NR; i++) {
        sub(/:$/, "", name[i])
        print name[i], start[i], (i < NR ? start[i + 1] : end + 1)
      }
    }
  ' | while read -r NAME FROM TO; do
    echo "$NAME $(sh "$CI_DIR/progressive-metrics.sh" "$WORK_DIR/traffic.csv" "$FROM" "$TO")"
  done
}

during_metrics() {
  DURING_FROM="$(grep -m 1 ' phase step-' "$OUT_DIR/events.txt" | cut -d ' ' -f 1)"
  DURING_TO="$(grep ' phase after' "$OUT_DIR/events.txt" | cut -d ' ' -f 1)"
  echo "during* $(sh "$CI_DIR/progressive-metrics.sh" "$WORK_DIR/traffic.csv" "$DURING_FROM" "$DURING_TO")"
}

value() {
  echo "$2" | tr ' ' '\n' | sed -n "s/^$1=//p"
}

step_passed() {
  awk -v requests="$(value requests "$1")" -v error="$(value 'error%' "$1")" -v p95="$(value p95_ms "$1")" \
    -v min="$MIN_REQUESTS" -v max_error="$MAX_ERROR_PERCENT" -v max_p95="$MAX_P95_MS" '
    BEGIN {
      exit (requests >= min && error <= max_error && p95 <= max_p95) ? 0 : 1
    }
  '
}

run_steps() {
  if [ "$#" -gt 0 ]; then
    step "$@"
  else
    release_complete
  fi
}

step() {
  PERCENT="$1"
  shift
  flags rollout "$FLAG" "$PERCENT"
  event "phase step-$PERCENT: $FLAG on for $PERCENT% of the users"
  sleep "$REFRESH_WAIT_SECONDS"
  FROM="$(date -u +%s)"
  sleep "$STEP_SECONDS"
  METRICS="$(window_metrics "$FROM" "$(date -u +%s)")"
  echo "step $PERCENT% (validation window $FROM..$(date -u +%s)): $METRICS" | tee "$OUT_DIR/step-$PERCENT.txt"
  if step_passed "$METRICS"; then
    event "step $PERCENT% passed"
    run_steps "$@"
  else
    revoke "step $PERCENT% failed (limits: error% <= $MAX_ERROR_PERCENT, p95_ms <= $MAX_P95_MS, requests >= $MIN_REQUESTS): $METRICS"
  fi
}

release_complete() {
  event "phase after: $FLAG on for every user"
  sleep "$AFTER_SECONDS"
  stop_traffic
  echo "Progressive release of $FLAG in $ENV_NAME finished at 100%: $(flags rollout-state "$FLAG")" | tee "$OUT_DIR/result.txt"
}

revoke() {
  event "phase revocation: $1"
  flags rollout "$FLAG" 0
  event "$FLAG revoked to 0%"
  sleep "$REFRESH_WAIT_SECONDS"
  FROM="$(date -u +%s)"
  sleep "$VERIFY_SECONDS"
  SAFE="$(window_metrics "$FROM" "$(date -u +%s)")"
  echo "safe-state window $FROM..$(date -u +%s): $SAFE" | tee "$OUT_DIR/safe-state.txt"
  if [ "$(value requests "$SAFE")" -gt 0 ] && [ "$(value status200 "$SAFE")" -eq 0 ] && [ "$(value errors "$SAFE")" -eq 0 ]; then
    event "safe state verified: every request gets 404"
    echo "$1. $FLAG was revoked to 0% and the safe state (404 for every user) was verified." > "$OUT_DIR/result.txt"
  else
    event "safe state not verified"
    echo "$1. $FLAG was revoked to 0% but the safe state was not verified: $SAFE" > "$OUT_DIR/result.txt"
  fi
  event "phase after: $FLAG at 0%"
  sleep "$AFTER_SECONDS"
  stop_traffic
  cat "$OUT_DIR/result.txt"
  return 1
}

mkdir -p "$OUT_DIR"
: > "$OUT_DIR/events.txt"
rm -f "$OUT_DIR"/step-*.txt "$OUT_DIR/safe-state.txt" "$OUT_DIR/result.txt"
echo "Flag $FLAG in $ENV_NAME before the release: $(flags state "$FLAG")" | tee "$OUT_DIR/state-before.txt"
flags rollout "$FLAG" 0
sleep "$REFRESH_WAIT_SECONDS"
start_traffic
event "phase before: $FLAG at 0%"
sleep "$BEFORE_SECONDS"
run_steps $STEPS
