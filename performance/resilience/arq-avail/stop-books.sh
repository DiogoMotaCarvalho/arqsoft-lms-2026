#!/bin/sh
set -eu

. "$(cd "$(dirname "$0")" && pwd)/lib.sh"

BEFORE_SECONDS=60
OUTAGE_SECONDS="${OUTAGE_SECONDS:-60}"
LOAD_SECONDS=480
CONVERGENCE_ISBN="${CONVERGENCE_ISBN:-9781000000016}"
UNRELATED_PATHS="lending_by_number,create_lending"
OUT="${OUT:-$(result_dir arq-avail-stop-books)}"

phase_marks() {
  sed -n "s/^\([^ ]*\) scale ${STACK}_lms-books to 0$/\1 phase outage: lms-books scaled to 0/p; \
s/^\([^ ]*\) scale ${STACK}_lms-books to \([1-9][0-9]*\)$/\1 phase recovery: lms-books scaled to \2/p" \
    "$OUT/convergence/convergence.log" >> "$OUT/events.log"
}

check_disk
acquire_lock "${DEADLINE_SECONDS:-840}"
absolute_out
mkdir -p "$OUT/convergence"
record_stack
sample_stats "$OUT/stats.csv" &
STATS_PID=$!
background "$STATS_PID"
start_k6 normal "$LOAD_SECONDS"
wait_for_load
sleep "$BEFORE_SECONDS"
mark "convergence start, outage hold $OUTAGE_SECONDS s"
STATUS=0
CONVERGENCE_ISBN="$CONVERGENCE_ISBN" OUT_DIR="$OUT/convergence" OUTAGE_HOLD_SECONDS="$OUTAGE_SECONDS" ARQ_REPLICAS="$(configured_replicas lms-books)" \
  sh "$REPO_DIR/services/lms-gateway/scripts/convergence.sh" > "$OUT/convergence.out" 2>&1 || STATUS=$?
mark "convergence end with exit code $STATUS"
phase_marks
finish_k6
kill "$STATS_PID"
service_logs lms-lendings 15m "$OUT/lendings.log"
python3 "$HERE/gaps.py" "$OUT/raw.json" "$OUT/events.log" "$UNRELATED_PATHS" > "$OUT/summary.md"
{
  echo
  echo "Convergence exit code: $STATUS (0 = every pending saga step completed)"
  echo
  sed 's/^/    /' "$OUT/convergence/convergence.log"
} >> "$OUT/summary.md"
compress_raw
cat "$OUT/summary.md"
