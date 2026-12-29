#!/bin/sh
set -eu

OUT_DIR="$1"
DURATION='.metrics["http_req_duration{phase:load}"]'
FAILED='.metrics["http_req_failed{phase:load}"]'

statistic() {
  jq -s "map($1) | sort | {median: .[(length / 2 | floor)], min: .[0], max: .[-1]}" "$OUT_DIR"/run-*-summary.json \
    | jq -r --arg name "$2" '"| \($name) | \(.median * 100 | round / 100) | \(.min * 100 | round / 100) | \(.max * 100 | round / 100) |"'
}

echo "# Summary of $(basename "$(dirname "$OUT_DIR")")/$(basename "$OUT_DIR")"
echo
echo "Runs: $(ls "$OUT_DIR"/run-*-summary.json | wc -l | tr -d ' ')"
echo
echo "| Metric | Median | Min | Max |"
echo "|---|---|---|---|"
statistic "$DURATION[\"p(50)\"]" "p50 (ms)"
statistic "$DURATION[\"p(95)\"]" "p95 (ms)"
statistic "$DURATION[\"p(99)\"]" "p99 (ms)"
statistic ".metrics.http_reqs.rate" "Throughput (req/s)"
statistic "$FAILED.value * 100" "Errors (%)"
