#!/bin/sh
set -eu

OUT_DIR="$1"
SCENARIO="$2"
HERE="$(cd "$(dirname "$0")" && pwd)"

echo "# Summary of $(basename "$(dirname "$OUT_DIR")")/$(basename "$OUT_DIR")"
echo
echo "Scenario: $SCENARIO. Limits: errors <= 1%, longest gap without a success <= 5 s, full healthy instance count <= 60 s after the injection, rollback after >= 3 failed health checks."
echo
echo "| Run | Requests | Errors (%) | Errors after injection | Longest gap (s) | Gap start after injection (s) | Lowest healthy | Recovery (s) | Final update state | Image restored | Failing streak | Dropped iterations | Verdict |"
echo "|---|---|---|---|---|---|---|---|---|---|---|---|---|"
for EVENTS in "$OUT_DIR"/run-*-events.txt; do
  RUN="$(basename "$EVENTS" -events.txt)"
  DROPPED="$(jq -r '.metrics.dropped_iterations.count // 0' "$OUT_DIR/$RUN-summary.json" 2> /dev/null || echo n/a)"
  python3 "$HERE/analyze.py" "$SCENARIO" "$OUT_DIR/$RUN-raw.json.gz" "$EVENTS" "$OUT_DIR/$RUN-tasks.txt" \
    | jq -r --arg run "$RUN" --arg dropped "$DROPPED" '"| \($run) | \(.requests) | \(if .error_rate == null then "n/a" else (.error_rate * 10000 | round / 100) end) | \(.failed_after_inject) | \(.longest_gap_seconds) | \(.longest_gap_start_after_inject_seconds) | \(.lowest_healthy_after_inject)/\(.replicas) | \(.recovery_seconds) | \(.final_update_state) | \(.image_restored) | \(.max_failing_streak) | \($dropped) | \(.verdict) |"'
done
