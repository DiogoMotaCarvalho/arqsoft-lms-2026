#!/bin/sh
set -eu

RATE="${RATE:?Set RATE to 0.5 x Y in requests per second}"
REPLICAS="${1:-1}"

HERE="$(cd "$(dirname "$0")" && pwd)"
REPO_DIR="$(cd "$HERE/../../.." && pwd)"
STACK_SH="$REPO_DIR/performance/load/arq-baseline/stack.sh"
STATS_SH="$REPO_DIR/performance/load/arq-baseline/stats.sh"
K6_IMAGE="${K6_IMAGE:-grafana/k6:0.54.0}"
PORT="${MONO_PORT:-8090}"
BEFORE_SECONDS=60
OUTAGE_SECONDS=60
AFTER_SECONDS=120
SHA="$(git -C "$REPO_DIR" rev-parse --short "${BASELINE_REF:-p2-arqsoft-baseline}^{commit}")"
OUT="${OUT:-$REPO_DIR/performance/results/arq-baseline-db-stop/$(date +%Y-%m-%d)-$SHA/x$REPLICAS}"

mark() {
  echo "$(date -u +%Y-%m-%dT%H:%M:%SZ) $1" >> "$OUT/events.log"
}

mkdir -p "$OUT"
"$STACK_SH" digest > "$OUT/stack.txt"
"$STATS_SH" "$OUT/stats.csv" &
STATS_PID=$!

set -- docker run --rm --network host -v "$HERE:/scripts:ro" -v "$OUT:/out" \
  -e "BASE_URL=http://localhost:$PORT" -e "RATE=$RATE" \
  -e "DURATION_SECONDS=$((BEFORE_SECONDS + OUTAGE_SECONDS + AFTER_SECONDS))" \
  "$K6_IMAGE" run --quiet --summary-export /out/summary.json --out json=/out/raw.json /scripts/db-stop.js
echo "$*" > "$OUT/command.txt"
mark "k6 start rate=$RATE"
"$@" > "$OUT/k6.log" 2>&1 &
K6_PID=$!

sleep "$BEFORE_SECONDS"
mark "db stop: docker service scale lms-mono_db=0"
docker service scale --detach lms-mono_db=0 >> "$OUT/events.log" 2>&1
sleep "$OUTAGE_SECONDS"
mark "db start: docker service scale lms-mono_db=1"
docker service scale --detach lms-mono_db=1 >> "$OUT/events.log" 2>&1

wait "$K6_PID" || mark "k6 exited with $?"
mark "k6 end"
kill "$STATS_PID"
docker service logs --timestamps --since 10m lms-mono_app > "$OUT/app.log" 2>&1 &
LOGS_PID=$!
sleep 30
kill "$LOGS_PID" 2> /dev/null || true
gzip -f "$OUT/app.log"
python3 "$HERE/db_stop_summary.py" "$OUT/raw.json" "$OUT/events.log" > "$OUT/summary.md"
gzip -f "$OUT/raw.json"
cat "$OUT/summary.md"
