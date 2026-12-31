#!/bin/sh
set -eu

. "$(cd "$(dirname "$0")" && pwd)/lib.sh"

SERVICE="${SERVICE:-lms-lendings}"
BEFORE_SECONDS=60
AFTER_SECONDS=180
RECOVERY_LIMIT_SECONDS=60
OUT="${OUT:-$(result_dir arq-avail-kill-lendings)}"

wait_for_full_count() {
  EXPECTED="$(configured_replicas "$SERVICE")"
  START="$(date +%s)"
  while [ "$(healthy_replicas "$SERVICE")" -lt "$EXPECTED" ] && [ $(($(date +%s) - START)) -lt "$AFTER_SECONDS" ]; do
    sleep 1
  done
  ELAPSED=$(($(date +%s) - START))
  if [ "$(healthy_replicas "$SERVICE")" -ge "$EXPECTED" ]; then
    mark "phase recovered: $EXPECTED of $EXPECTED $SERVICE instances healthy after $ELAPSED s (limit $RECOVERY_LIMIT_SECONDS s)"
  else
    mark "recovery timeout: $(healthy_replicas "$SERVICE") of $EXPECTED $SERVICE instances healthy after $ELAPSED s"
  fi
}

check_disk
acquire_lock "${DEADLINE_SECONDS:-600}"
absolute_out
record_stack
if [ "$(healthy_replicas "$SERVICE")" -ge 2 ]; then
  sample_stats "$OUT/stats.csv" &
  STATS_PID=$!
  background "$STATS_PID"
  start_k6 normal $((BEFORE_SECONDS + AFTER_SECONDS))
  wait_for_load
  sleep "$BEFORE_SECONDS"
  VICTIM="$(docker ps --filter "label=com.docker.swarm.service.name=${STACK}_$SERVICE" --filter health=healthy -q | head -1)"
  mark "phase outage: docker kill $VICTIM ($SERVICE)"
  docker kill "$VICTIM" >> "$OUT/events.log" 2>&1
  wait_for_full_count
  finish_k6
  kill "$STATS_PID"
  docker service ps --no-trunc "${STACK}_$SERVICE" > "$OUT/tasks.txt"
  service_logs lms-gateway 10m "$OUT/gateway.log"
  python3 "$HERE/gaps.py" "$OUT/raw.json" "$OUT/events.log" > "$OUT/summary.md"
  grep -E 'recover' "$OUT/events.log" >> "$OUT/summary.md" || true
  compress_raw
  cat "$OUT/summary.md"
else
  echo "$SERVICE has fewer than two healthy instances: abort" >&2
  exit 1
fi
