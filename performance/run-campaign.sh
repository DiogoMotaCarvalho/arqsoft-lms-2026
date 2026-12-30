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
MIN_FREE_GB="${MIN_FREE_GB:-15}"
DATA_VOLUME="${DATA_VOLUME:-/System/Volumes/Data}"

PERF_DIR="$(cd "$(dirname "$0")" && pwd)"
STACK="${STACK:-lms-$ENV_NAME}"
SEED_ENV="$PERF_DIR/.seed.env"
SCALE_SERVICE="${SCALE_SERVICE:-}"
WORK_DIR="$(mktemp -d)"
trap 'rm -rf "$WORK_DIR"' EXIT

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
  if docker cp "$CONTAINER:/tmp/raw.json.gz" "$OUT_DIR/$NAME-raw.json.gz" > /dev/null 2>&1; then
    "$PERF_DIR/compact-raw.sh" "$OUT_DIR/$NAME-raw.json.gz"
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
      | grep -E "^(${STACK}_|k6-$CAMPAIGN-)" | sed "s/^/$NOW,/" >> "$1" || true
    sleep "$STATS_INTERVAL_SECONDS"
  done
}

instance_counts() {
  {
    echo "$1 $(date -u +%Y-%m-%dT%H:%M:%SZ)"
    docker service ls --filter "name=${STACK}_" --format "{{.Name}} {{.Replicas}} {{.Image}}"
  } >> "$OUT_DIR/instances.txt"
}

follow_metrics() {
  until docker exec "k6-$CAMPAIGN-$1-$$" test -f /tmp/live.json > /dev/null 2>&1; do
    sleep 1
  done
  docker exec "k6-$CAMPAIGN-$1-$$" sh -c 'tail -n +1 -f /tmp/live.json | grep --line-buffered -E "\"metric\":\"http_req(s|_duration)\""' > "$2" 2> /dev/null
}

start_scaler() {
  LIVE="$WORK_DIR/$1-live.json"
  : > "$LIVE"
  docker service scale --detach "${STACK}_$SCALE_SERVICE=$APP_REPLICAS" > /dev/null
  follow_metrics "$1" "$LIVE" &
  FOLLOWER=$!
  STOP_FILE="$WORK_DIR/$1.stop" STACK="$STACK" Y="$Y" \
    "$PERF_DIR/../infra/ci/scale.sh" "$ENV_NAME" "$SCALE_SERVICE" "$LIVE" "$OUT_DIR/$1-scale.log" &
  SCALER=$!
}

stop_scaler() {
  touch "$WORK_DIR/$1.stop"
  wait "$SCALER" || true
  kill "$FOLLOWER" 2> /dev/null || true
}

check_free_disk() {
  FREE_GB="$(df -g "$DATA_VOLUME" | awk 'NR == 2 { print $4 }')"
  if [ "$FREE_GB" -ge "$MIN_FREE_GB" ]; then
    echo "$1: $FREE_GB GB free on $DATA_VOLUME" | tee -a "$OUT_DIR/command.txt"
  else
    echo "$1: only $FREE_GB GB free on $DATA_VOLUME, below $MIN_FREE_GB GB: campaign aborted" | tee -a "$OUT_DIR/command.txt"
    exit 1
  fi
}

other_containers() {
  echo "$1: other containers on the local engine: $(docker --host "${LOCAL_DOCKER_HOST:-unix://$HOME/.docker/run/docker.sock}" ps --format '{{.Names}}' 2> /dev/null | grep -v '^lms-p2' | tr '\n' ' ')" >> "$OUT_DIR/command.txt"
}

measured_run() {
  RUN="run-$1"
  check_free_disk "before $RUN"
  other_containers "start of $RUN"
  if [ -n "$SCALE_SERVICE" ]; then
    start_scaler "$RUN"
  else
    echo "No scaling in $RUN"
  fi
  instance_counts "before $RUN"
  sample_stats "$OUT_DIR/$RUN-stats.csv" &
  SAMPLER=$!
  if [ -n "$SCALE_SERVICE" ]; then
    k6 "$WORKLOAD.js" "$RUN" "$PROFILE" run --summary-export /tmp/summary.json --out json=/tmp/raw.json.gz --out json=/tmp/live.json
  else
    k6 "$WORKLOAD.js" "$RUN" "$PROFILE" run --summary-export /tmp/summary.json --out json=/tmp/raw.json.gz
  fi
  kill "$SAMPLER"
  instance_counts "after $RUN"
  other_containers "end of $RUN"
  if [ -n "$SCALE_SERVICE" ]; then
    stop_scaler "$RUN"
  else
    echo "No scaler to stop in $RUN"
  fi
}

mkdir -p "$OUT_DIR"
ensure_seed_password
{
  echo "date: $(date -u +%Y-%m-%dT%H:%M:%SZ)"
  echo "command: RUNS=$RUNS ENV_NAME=$ENV_NAME STACK=$STACK SCALE_SERVICE=$SCALE_SERVICE Y=${Y:-} DURATION=${DURATION:-} STEP_START=${STEP_START:-} STEP_INCREMENT=${STEP_INCREMENT:-} STEP_COUNT=${STEP_COUNT:-} STEP_HOLD=${STEP_HOLD:-} $0 $CAMPAIGN $WORKLOAD $PROFILE $4"
  echo "repository commit: $(git -C "$PERF_DIR" rev-parse HEAD)"
  echo "deployed commit: $COMMIT"
  echo "k6 image: $K6_IMAGE"
  docker service ls --filter "name=${STACK}_" --format "service: {{.Name}} {{.Image}}"
} > "$OUT_DIR/command.txt"

check_free_disk "before the seed"
k6 seed.js seed "$PROFILE" run
k6 "$WORKLOAD.js" warmup warmup run
I=1
while [ "$I" -le "$RUNS" ]; do
  measured_run "$I"
  I=$((I + 1))
done
"$PERF_DIR/summarize.sh" "$OUT_DIR" > "$OUT_DIR/summary.md"
echo "Results in $OUT_DIR"
