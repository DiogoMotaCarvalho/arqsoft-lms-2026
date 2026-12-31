#!/bin/sh
set -eu

. "$(cd "$(dirname "$0")" && pwd)/lib.sh"

SERVICE="${SERVICE:-lms-books}"
MIN_REPLICAS="${MIN_REPLICAS:-2}"
OUT="${OUT:-$(result_dir arq-elasticity)}"

sample_replicas() {
  echo "timestamp,configured,healthy" > "$1"
  while true; do
    echo "$(date -u +%Y-%m-%dT%H:%M:%SZ),$(configured_replicas "$SERVICE"),$(healthy_replicas "$SERVICE")" >> "$1"
    sleep "$STATS_INTERVAL"
  done
}

check_disk
acquire_lock "${DEADLINE_SECONDS:-1110}"
absolute_out
docker service scale --detach "${STACK}_$SERVICE=$MIN_REPLICAS" > /dev/null
record_stack
sample_stats "$OUT/stats.csv" &
STATS_PID=$!
background "$STATS_PID"
sample_replicas "$OUT/replicas.csv" &
REPLICAS_PID=$!
background "$REPLICAS_PID"
start_k6 peak
wait_for_load
STOP_FILE="$OUT/scale.stop" STACK="$STACK" Y="$Y" MIN_REPLICAS="$MIN_REPLICAS" \
  sh "$REPO_DIR/infra/ci/scale.sh" arq "$SERVICE" "$OUT/raw.json" "$OUT/scale.log" &
SCALER_PID=$!
background "$SCALER_PID"
echo "STOP_FILE=$OUT/scale.stop STACK=$STACK Y=$Y MIN_REPLICAS=$MIN_REPLICAS infra/ci/scale.sh arq $SERVICE $OUT/raw.json $OUT/scale.log" \
  >> "$OUT/command.txt"
finish_k6
touch "$OUT/scale.stop"
wait "$SCALER_PID" || mark "scale.sh exited with $?"
kill "$STATS_PID" "$REPLICAS_PID"
docker service scale --detach "${STACK}_$SERVICE=$MIN_REPLICAS" > /dev/null
mark "reset $SERVICE to $MIN_REPLICAS"
rm -f "$OUT/scale.stop"
compress_raw
{
  echo "| second | rate (req/s) | p95 (ms) | error rate (%) |"
  echo "|---|---|---|---|"
  sh "$REPO_DIR/performance/timeline.sh" "$OUT/raw.json.gz" 30 | awk '{ printf "| %s | %s | %s | %s |\n", $1, $2, $3, $4 }'
  echo
  echo "Scaling decisions:"
  echo
  grep ' scale ' "$OUT/scale.log" | sed 's/^/    /' || echo "    none"
} > "$OUT/summary.md"
cat "$OUT/summary.md"
