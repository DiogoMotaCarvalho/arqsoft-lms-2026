#!/bin/sh
set -eu

CAMPAIGN="$1"
WORKLOAD="$2"
PROFILE="$3"
COMMIT="$(printf %.7s "$4")"
RUNS="${RUNS:-3}"
ENV_NAME="${ENV_NAME:-staging}"
K6_IMAGE="grafana/k6:0.54.0@sha256:1f40432b1cbe7234e977f96c362c9bc550a2d2b583d014dd8669fe40d3e9e755"
STATS_INTERVAL_SECONDS=5

PERF_DIR="$(cd "$(dirname "$0")" && pwd)"
STACK="lms-$ENV_NAME"
SEED_ENV="$PERF_DIR/.seed.env"

. "$PERF_DIR/../infra/stack/env/$ENV_NAME.env"
BOOKS_URL="${BOOKS_URL:-http://localhost:$BOOKS_PORT}"
USERS_URL="${USERS_URL:-http://localhost:$USERS_PORT}"

OUT_DIR="$PERF_DIR/results/$CAMPAIGN/$(date -u +%Y-%m-%d)-$COMMIT"

ensure_seed_password() {
  if [ -f "$SEED_ENV" ]; then
    echo "Using the seed password in $SEED_ENV"
  else
    umask 077
    printf 'SEED_PASSWORD=%s\n' "$(openssl rand -base64 24 | tr -d '/+=')" > "$SEED_ENV"
    echo "Created the seed password in $SEED_ENV"
  fi
  . "$SEED_ENV"
}

k6() {
  SCRIPT="$1"
  NAME="$2"
  RUN_PROFILE="$3"
COMMIT="$(printf %.7s "$4")"
  shift 3
  CONTAINER="k6-$CAMPAIGN-$NAME-$$"
  docker create --name "$CONTAINER" --network host \
    -e BOOKS_URL="$BOOKS_URL" -e USERS_URL="$USERS_URL" -e SEED_PASSWORD="$SEED_PASSWORD" \
    -e Y="${Y:-0}" -e PROFILE="$RUN_PROFILE" -e DURATION="${DURATION:-5m}" -e WARMUP_RATE="${WARMUP_RATE:-10}" \
    -e STEP_START="${STEP_START:-10}" -e STEP_INCREMENT="${STEP_INCREMENT:-10}" -e STEP_COUNT="${STEP_COUNT:-10}" \
    -e STEP_HOLD="${STEP_HOLD:-1m}" \
    "$K6_IMAGE" "$@" "/scripts/$SCRIPT" > /dev/null
  docker cp "$PERF_DIR/load/." "$CONTAINER:/scripts" > /dev/null
  STATUS=0
  docker start -a "$CONTAINER" > "$OUT_DIR/$NAME.log" 2>&1 || STATUS=$?
  docker cp "$CONTAINER:/tmp/summary.json" "$OUT_DIR/$NAME-summary.json" > /dev/null 2>&1 || true
  if docker cp "$CONTAINER:/tmp/raw.json" "$OUT_DIR/$NAME-raw.json" > /dev/null 2>&1; then
    gzip -f "$OUT_DIR/$NAME-raw.json"
  else
    echo "k6 $NAME wrote no raw output"
  fi
  docker rm "$CONTAINER" > /dev/null
  echo "k6 $NAME finished with exit code $STATUS" | tee -a "$OUT_DIR/command.txt"
}

sample_stats() {
  echo "timestamp,container,cpu_percent,mem_usage,mem_percent" > "$1"
  while true; do
    NOW="$(date -u +%Y-%m-%dT%H:%M:%SZ)"
    docker stats --no-stream --format "{{.Name}},{{.CPUPerc}},{{.MemUsage}},{{.MemPerc}}" \
      | grep "^${STACK}_" | sed "s/^/$NOW,/" >> "$1" || true
    sleep "$STATS_INTERVAL_SECONDS"
  done
}

instance_counts() {
  {
    echo "$1 $(date -u +%Y-%m-%dT%H:%M:%SZ)"
    docker service ls --filter "name=${STACK}_" --format "{{.Name}} {{.Replicas}} {{.Image}}"
  } >> "$OUT_DIR/instances.txt"
}

measured_run() {
  RUN="run-$1"
  instance_counts "before $RUN"
  sample_stats "$OUT_DIR/$RUN-stats.csv" &
  SAMPLER=$!
  k6 "$WORKLOAD.js" "$RUN" "$PROFILE" run --summary-export /tmp/summary.json --out json=/tmp/raw.json
  kill "$SAMPLER"
  instance_counts "after $RUN"
}

mkdir -p "$OUT_DIR"
ensure_seed_password
{
  echo "date: $(date -u +%Y-%m-%dT%H:%M:%SZ)"
  echo "command: RUNS=$RUNS ENV_NAME=$ENV_NAME Y=${Y:-} DURATION=${DURATION:-} STEP_START=${STEP_START:-} STEP_INCREMENT=${STEP_INCREMENT:-} STEP_COUNT=${STEP_COUNT:-} STEP_HOLD=${STEP_HOLD:-} $0 $CAMPAIGN $WORKLOAD $PROFILE $4"
  echo "repository commit: $(git -C "$PERF_DIR" rev-parse HEAD)"
  echo "deployed commit: $COMMIT"
  echo "k6 image: $K6_IMAGE"
  docker service ls --filter "name=${STACK}_" --format "service: {{.Name}} {{.Image}}"
} > "$OUT_DIR/command.txt"

k6 seed.js seed "$PROFILE" run
k6 "$WORKLOAD.js" warmup warmup run
I=1
while [ "$I" -le "$RUNS" ]; do
  measured_run "$I"
  I=$((I + 1))
done
"$PERF_DIR/summarize.sh" "$OUT_DIR" > "$OUT_DIR/summary.md"
echo "Results in $OUT_DIR"
