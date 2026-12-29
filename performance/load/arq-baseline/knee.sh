#!/bin/sh
set -eu

REPLICAS="${1:-1}"
RUNS="${RUNS:-3}"

HERE="$(cd "$(dirname "$0")" && pwd)"
REPO_DIR="$(cd "$HERE/../../.." && pwd)"
K6_IMAGE="${K6_IMAGE:-grafana/k6:0.54.0}"
PORT="${MONO_PORT:-8090}"
SHA="$(git -C "$REPO_DIR" rev-parse --short "${BASELINE_REF:-p2-arqsoft-baseline}^{commit}")"
OUT_ROOT="${OUT_ROOT:-$REPO_DIR/performance/results/arq-baseline-knee/$(date +%Y-%m-%d)-$SHA/x$REPLICAS}"

reset_stack() {
  "$HERE/stack.sh" down || true
  sleep 20
  docker volume rm lms-mono_mono-db-data > /dev/null 2>&1 || true
  "$HERE/stack.sh" deploy "$REPLICAS"
}

run_once() {
  RUN_DIR="$OUT_ROOT/run-$1"
  mkdir -p "$RUN_DIR"
  reset_stack > "$RUN_DIR/stack.txt"
  "$HERE/stats.sh" "$RUN_DIR/stats.csv" &
  STATS_PID=$!
  set -- docker run --rm --network host -v "$HERE:/scripts:ro" -v "$RUN_DIR:/out" \
    -e "BASE_URL=http://localhost:$PORT" -e "RUN_ID=x$REPLICAS-r$1-$(date +%s)" \
    -e "STEPS=${STEPS:-5,10,20,30,40,60,80,100,130,160,200}" \
    -e "STEP_SECONDS=${STEP_SECONDS:-60}" -e "WARMUP_SECONDS=${WARMUP_SECONDS:-60}" \
    "$K6_IMAGE" run --quiet --summary-export /out/summary.json --out json=/out/raw.json /scripts/knee.js
  echo "$*" > "$RUN_DIR/command.txt"
  "$@" > "$RUN_DIR/k6.log" 2>&1 || echo "k6 exited with $?" >> "$RUN_DIR/k6.log"
  kill "$STATS_PID"
  python3 "$HERE/knee_summary.py" "$RUN_DIR/raw.json" > "$RUN_DIR/steps.md"
  gzip -f "$RUN_DIR/raw.json"
  cat "$RUN_DIR/steps.md"
}

RUN=1
while [ "$RUN" -le "$RUNS" ]; do
  run_once "$RUN"
  RUN=$((RUN + 1))
done
