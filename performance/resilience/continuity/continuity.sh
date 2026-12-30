#!/bin/sh
set -eu

SCENARIO="$1"
WORKLOAD="$2"
COMMIT="$(printf %.7s "$3")"
RUNS="${RUNS:-3}"
ENV_NAME="${ENV_NAME:-staging}"
Y="${Y:?Y is required}"
K6_IMAGE="grafana/k6:0.54.0@sha256:1f40432b1cbe7234e977f96c362c9bc550a2d2b583d014dd8669fe40d3e9e755"
MIN_FREE_GB="${MIN_FREE_GB:-15}"
DATA_VOLUME="${DATA_VOLUME:-/System/Volumes/Data}"

HERE="$(cd "$(dirname "$0")" && pwd)"
PERF_DIR="$(cd "$HERE/../.." && pwd)"
STACK="${STACK:-lms-$ENV_NAME}"
SEED_ENV="$PERF_DIR/.seed.env"

. "$PERF_DIR/../infra/stack/env/$ENV_NAME.env"
BOOKS_URL="${BOOKS_URL:-http://localhost:$BOOKS_PORT}"
USERS_URL="${USERS_URL:-http://localhost:$USERS_PORT}"

case "$SCENARIO" in
  update)
    CAMPAIGN="continuity-ES-CONT-01"
    DEFAULT_DURATION=5m
    ;;
  kill)
    CAMPAIGN="continuity-ES-CONT-02"
    DEFAULT_DURATION=5m
    ;;
  rollback)
    CAMPAIGN="continuity-ES-CONT-03"
    DEFAULT_DURATION=7m
    ;;
  *)
    echo "Unknown scenario $SCENARIO (update, kill or rollback)"
    exit 2
    ;;
esac
case "$WORKLOAD" in
  books)
    DEFAULT_SERVICE=lms-books
    ;;
  login)
    DEFAULT_SERVICE=lms-authnusers
    ;;
  *)
    echo "Unknown workload $WORKLOAD (books or login)"
    exit 2
    ;;
esac
SERVICE="${SERVICE:-$DEFAULT_SERVICE}"
DURATION="${DURATION:-$DEFAULT_DURATION}"
INJECT_AFTER_SECONDS="${INJECT_AFTER_SECONDS:-60}"
OUT_DIR="$PERF_DIR/results/$CAMPAIGN-$WORKLOAD/$(date -u +%Y-%m-%d)-$COMMIT"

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

check_free_disk() {
  FREE_GB="$(df -g "$DATA_VOLUME" | awk 'NR == 2 { print $4 }')"
  if [ "$FREE_GB" -ge "$MIN_FREE_GB" ]; then
    echo "$1: $FREE_GB GB free on $DATA_VOLUME" | tee -a "$OUT_DIR/command.txt"
  else
    echo "$1: only $FREE_GB GB free on $DATA_VOLUME, below $MIN_FREE_GB GB: campaign aborted" | tee -a "$OUT_DIR/command.txt"
    exit 1
  fi
}

k6() {
  SCRIPT="$1"
  NAME="$2"
  RUN_PROFILE="$3"
  shift 3
  CONTAINER="k6-$CAMPAIGN-$NAME-$$"
  docker create --name "$CONTAINER" --network host \
    -e BOOKS_URL="$BOOKS_URL" -e USERS_URL="$USERS_URL" -e SEED_PASSWORD="$SEED_PASSWORD" \
    -e Y="$Y" -e PROFILE="$RUN_PROFILE" -e DURATION="$DURATION" -e WARMUP_RATE="${WARMUP_RATE:-10}" \
    -e MAX_VUS="${MAX_VUS:-500}" \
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

other_containers() {
  echo "$1: other containers on the local engine: $(docker --host "${LOCAL_DOCKER_HOST:-unix://$HOME/.docker/run/docker.sock}" ps --format '{{.Names}}' 2> /dev/null | grep -v '^lms-p2' | tr '\n' ' ')" >> "$OUT_DIR/command.txt"
}

mark() {
  echo "$("$HERE/clock.sh") $2" >> "$1"
}

measured_run() {
  RUN="run-$1"
  EVENTS="$OUT_DIR/$RUN-events.txt"
  : > "$EVENTS"
  check_free_disk "before $RUN"
  other_containers "start of $RUN"
  "$HERE/healthy.sh" "${STACK}_$SERVICE" > /dev/null
  mark "$EVENTS" "clock-offset $("$HERE/clock-offset.sh")"
  mark "$EVENTS" "replicas $(docker service inspect -f '{{.Spec.Mode.Replicated.Replicas}}' "${STACK}_$SERVICE")"
  mark "$EVENTS" "image $(docker service inspect -f '{{.Spec.TaskTemplate.ContainerSpec.Image}}' "${STACK}_$SERVICE")"
  "$HERE/watch.sh" "${STACK}_$SERVICE" "$EVENTS" "$OUT_DIR/$RUN.stop" &
  WATCHER=$!
  k6 "$WORKLOAD.js" "$RUN" normal run --summary-export /tmp/summary.json --out json=/tmp/raw.json.gz &
  LOAD=$!
  sleep "$INJECT_AFTER_SECONDS"
  mark "$EVENTS" "inject $SCENARIO"
  "$HERE/inject.sh" "$SCENARIO" "${STACK}_$SERVICE" > "$OUT_DIR/$RUN-inject.txt" 2>&1 || mark "$EVENTS" "inject-failed"
  mark "$EVENTS" "inject-command-returned"
  wait "$LOAD" || true
  mark "$EVENTS" "k6-end"
  touch "$OUT_DIR/$RUN.stop"
  wait "$WATCHER" || true
  rm -f "$OUT_DIR/$RUN.stop"
  other_containers "end of $RUN"
  "$HERE/evidence.sh" "${STACK}_$SERVICE" > "$OUT_DIR/$RUN-tasks.txt" 2>&1 || true
}

mkdir -p "$OUT_DIR"
ensure_seed_password
{
  echo "date: $(date -u +%Y-%m-%dT%H:%M:%SZ)"
  echo "command: RUNS=$RUNS ENV_NAME=$ENV_NAME STACK=$STACK SERVICE=$SERVICE Y=$Y DURATION=$DURATION INJECT_AFTER_SECONDS=$INJECT_AFTER_SECONDS MAX_VUS=${MAX_VUS:-500} ROLLBACK_IMAGE=${ROLLBACK_IMAGE:-} $0 $SCENARIO $WORKLOAD $3"
  echo "repository commit: $(git -C "$PERF_DIR" rev-parse HEAD)"
  echo "deployed commit: $COMMIT"
  echo "k6 image: $K6_IMAGE"
  docker service ls --filter "name=${STACK}_" --format "service: {{.Name}} {{.Replicas}} {{.Image}}"
} > "$OUT_DIR/command.txt"

check_free_disk "before the seed"
k6 seed.js seed normal run
k6 "$WORKLOAD.js" warmup warmup run
I=1
while [ "$I" -le "$RUNS" ]; do
  measured_run "$I"
  I=$((I + 1))
done
"$HERE/summarize.sh" "$OUT_DIR" "$SCENARIO" > "$OUT_DIR/summary.md"
cat "$OUT_DIR/summary.md"
echo "Results in $OUT_DIR"
