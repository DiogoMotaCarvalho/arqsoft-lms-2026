#!/bin/sh
set -eu

OUT_DIR="$1"
STEP_START="$(sed -n 's/.* STEP_START=\([0-9][0-9]*\) .*/\1/p' "$OUT_DIR/command.txt")"
STEP_START="${STEP_START:-10}"
STEP_INCREMENT="$(sed -n 's/.* STEP_INCREMENT=\([0-9][0-9]*\) .*/\1/p' "$OUT_DIR/command.txt")"
STEP_INCREMENT="${STEP_INCREMENT:-10}"
STEP_SECONDS="${STEP_SECONDS:-70}"
P95_LIMIT_MS=500
ERROR_LIMIT_PERCENT=1

PERF_DIR="$(cd "$(dirname "$0")" && pwd)"

knee_of_run() {
  "$PERF_DIR/timeline.sh" "$1" "$STEP_SECONDS" \
    | awk -v start="$STEP_START" -v inc="$STEP_INCREMENT" -v step="$STEP_SECONDS" \
          -v p95="$P95_LIMIT_MS" -v err="$ERROR_LIMIT_PERCENT" '
        knee == "" && ($3 > p95 || $4 > err) { knee = start + ($1 / step) * inc }
        END { if (knee == "") { print "none" } else { print knee } }'
}

echo "| Run | Capacity knee (req/s) |"
echo "|---|---|"
for RAW in "$OUT_DIR"/run-*-raw.json.gz; do
  RUN="$(basename "$RAW" -raw.json.gz)"
  echo "| $RUN | $(knee_of_run "$RAW") |" | tee -a "$OUT_DIR/.knees"
done
MEDIAN="$(awk -F'|' '{ print $3 }' "$OUT_DIR/.knees" | tr -d ' ' | sort -n | awk '{ v[NR] = $1 } END { print v[int((NR + 1) / 2)] }')"
rm "$OUT_DIR/.knees"
echo "| median | $MEDIAN |"
