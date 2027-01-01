#!/bin/sh
set -eu

AVAIL_DIR="$(cd "$(dirname "$0")/../arq-avail" && pwd)"
. "$AVAIL_DIR/lib.sh"

SERVICE="${SERVICE:-lms-lendings}"
BEFORE_SECONDS=60
AFTER_SECONDS=60
UPDATE_LIMIT_SECONDS="${UPDATE_LIMIT_SECONDS:-420}"
LOAD_SECONDS="${LOAD_SECONDS:-$((BEFORE_SECONDS + UPDATE_LIMIT_SECONDS + AFTER_SECONDS))}"
OUT="${OUT:-$(result_dir arq-rolling-update-improved)}"

update_state() {
  docker service inspect --format '{{if .UpdateStatus}}{{.UpdateStatus.State}}{{end}}' "${STACK}_$SERVICE"
}

wait_for_update() {
  START="$(date +%s)"
  STATE="$(update_state)"
  while [ "$STATE" != "completed" ] && [ "$STATE" != "rollback_completed" ] && [ "$STATE" != "paused" ] \
    && [ $(($(date +%s) - START)) -lt "$UPDATE_LIMIT_SECONDS" ]; do
    sleep 2
    STATE="$(update_state)"
  done
  mark "phase after: update state $STATE after $(($(date +%s) - START)) s"
}

check_disk
acquire_lock "${DEADLINE_SECONDS:-$((LOAD_SECONDS + 300))}"
absolute_out
record_stack
if [ "$(healthy_replicas "$SERVICE")" -ge 2 ]; then
  sample_stats "$OUT/stats.csv" &
  STATS_PID=$!
  background "$STATS_PID"
  start_k6 normal "$LOAD_SECONDS"
  wait_for_load
  sleep "$BEFORE_SECONDS"
  REVISION="rolling-$(date -u +%Y%m%dT%H%M%SZ)"
  mark "phase update: docker service update --env-add LMS_REVISION=$REVISION ($SERVICE)"
  bounded "$UPDATE_LIMIT_SECONDS" docker service update --detach --env-add "LMS_REVISION=$REVISION" "${STACK}_$SERVICE" \
    >> "$OUT/events.log" 2>&1
  wait_for_update
  finish_k6
  kill "$STATS_PID"
  docker service ps --no-trunc "${STACK}_$SERVICE" > "$OUT/tasks.txt"
  service_logs lms-gateway 15m "$OUT/gateway.log"
  service_logs "$SERVICE" 15m "$OUT/service.log"
  python3 "$AVAIL_DIR/gaps.py" "$OUT/raw.json" "$OUT/events.log" > "$OUT/summary.md"
  grep -E 'update state' "$OUT/events.log" >> "$OUT/summary.md" || true
  compress_raw
  cat "$OUT/summary.md"
else
  echo "$SERVICE has fewer than two healthy instances: abort" >&2
  exit 1
fi
