#!/bin/sh
set -eu

ENV_NAME="$1"
SERVICE="$2"
METRICS_FILE="$3"
LOG_FILE="${4:-/dev/stdout}"

STACK="${STACK:-lms-$ENV_NAME}"
TARGET="${STACK}_${SERVICE}"
Y="${Y:?Y is required}"
P95_LIMIT_MS="${P95_LIMIT_MS:-500}"
UP_AFTER_SECONDS="${UP_AFTER_SECONDS:-60}"
DOWN_AFTER_SECONDS="${DOWN_AFTER_SECONDS:-180}"
WINDOW_SECONDS="${WINDOW_SECONDS:-60}"
INTERVAL_SECONDS="${INTERVAL_SECONDS:-10}"
MIN_REPLICAS="${MIN_REPLICAS:-2}"
MAX_REPLICAS="${MAX_REPLICAS:-4}"
STOP_FILE="${STOP_FILE:-$METRICS_FILE.stop}"
TICKS="${TICKS:-0}"

ABOVE_SINCE=""
BELOW_SINCE=""
WORK_FILE="$(mktemp)"
trap 'rm -f "$WORK_FILE" "$WORK_FILE.count"' EXIT

now() {
  if [ -n "${SCALE_NOW:-}" ]; then
    echo "$SCALE_NOW"
  else
    date -u +%s
  fi
}

iso() {
  date -u -d "@$1" +%Y-%m-%dT%H:%M:%S 2> /dev/null || date -u -r "$1" +%Y-%m-%dT%H:%M:%S
}

window() {
  FROM="$(iso $(($1 - WINDOW_SECONDS)))"
  TO="$(iso "$1")"
  tail -n "${WINDOW_LINES:-$((2 * 2 * Y * WINDOW_SECONDS))}" "$METRICS_FILE" 2> /dev/null \
    | grep '"phase":"load"' \
    | sed -E -n 's/.*"metric":"(http_reqs|http_req_duration)".*"time":"([^".]*)[^"]*","value":([0-9.e+-]*).*/\1 \2 \3/p' \
    | awk -v from="$FROM" -v to="$TO" '$2 > from && $2 <= to' \
    | awk -v window="$WINDOW_SECONDS" -v out="$WORK_FILE" '
        $1 == "http_req_duration" { print $3 > out; d++ }
        $1 == "http_reqs" { n++ }
        END { close(out); printf "%d %.2f\n", d, n / window }' > "$WORK_FILE.count"
  read -r POINTS RATE < "$WORK_FILE.count"
  if [ "$POINTS" -gt 0 ]; then
    echo "$(sort -n "$WORK_FILE" | sed -n "$(( (POINTS * 95 + 99) / 100 ))p") $RATE"
  else
    echo "0 $RATE"
  fi
}

replicas() {
  docker service inspect --format '{{.Spec.Mode.Replicated.Replicas}}' "$TARGET"
}

log() {
  echo "$(date -u -d "@$1" +%Y-%m-%dT%H:%M:%SZ 2> /dev/null || date -u -r "$1" +%Y-%m-%dT%H:%M:%SZ) $2" >> "$LOG_FILE"
}

scale_to() {
  docker service scale --detach "$TARGET=$2" > /dev/null
  log "$1" "scale $TARGET from $3 to $2: $4"
  ABOVE_SINCE=""
  BELOW_SINCE=""
}

track_above() {
  if [ "$(echo "$2 > $P95_LIMIT_MS" | bc)" -eq 1 ]; then
    ABOVE_SINCE="${ABOVE_SINCE:-$1}"
  else
    ABOVE_SINCE=""
  fi
}

track_below() {
  if [ "$(echo "$2 < 0.5 * $Y" | bc)" -eq 1 ]; then
    BELOW_SINCE="${BELOW_SINCE:-$1}"
  else
    BELOW_SINCE=""
  fi
}

decide() {
  CURRENT="$(replicas)"
  if [ -n "$ABOVE_SINCE" ] && [ $(($1 - ABOVE_SINCE)) -ge "$UP_AFTER_SECONDS" ] && [ "$CURRENT" -lt "$MAX_REPLICAS" ]; then
    scale_to "$1" $((CURRENT + 1)) "$CURRENT" "p95 $2 ms > $P95_LIMIT_MS ms for $(($1 - ABOVE_SINCE)) s"
  elif [ -n "$BELOW_SINCE" ] && [ $(($1 - BELOW_SINCE)) -ge "$DOWN_AFTER_SECONDS" ] && [ "$CURRENT" -gt "$MIN_REPLICAS" ]; then
    scale_to "$1" $((CURRENT - 1)) "$CURRENT" "rate $3 req/s < 0.5 x Y ($Y) for $(($1 - BELOW_SINCE)) s"
  else
    log "$1" "keep $TARGET at $CURRENT: p95 $2 ms, rate $3 req/s"
  fi
}

tick() {
  NOW="$(now)"
  set -- $(window "$NOW")
  P95="$(printf '%.0f' "$1")"
  RATE="$2"
  if [ "$(echo "$RATE > 0" | bc)" -eq 1 ]; then
    track_above "$NOW" "$P95"
    track_below "$NOW" "$RATE"
    decide "$NOW" "$P95" "$RATE"
  else
    log "$NOW" "no load data for $TARGET in the last $WINDOW_SECONDS s"
  fi
}

log "$(now)" "start $TARGET at $(replicas) replicas, Y $Y req/s, min $MIN_REPLICAS, max $MAX_REPLICAS"
COUNT=0
while [ ! -f "$STOP_FILE" ] && { [ "$TICKS" -eq 0 ] || [ "$COUNT" -lt "$TICKS" ]; }; do
  tick
  COUNT=$((COUNT + 1))
  if [ -z "${SCALE_NOW:-}" ]; then
    sleep "$INTERVAL_SECONDS"
  else
    SCALE_NOW=$((SCALE_NOW + INTERVAL_SECONDS))
  fi
done
log "$(now)" "stop $TARGET at $(replicas) replicas"
