#!/bin/sh
set -eu

HERE="$(cd "$(dirname "$0")" && pwd)"
REPO_DIR="$(cd "$HERE/../../.." && pwd)"
RESULTS_DIR="$REPO_DIR/performance/results"
DOC="${DOC:-$REPO_DIR/docs/arqsoft/performance.md}"
BEGIN="<!-- results:begin -->"
END="<!-- results:end -->"
CAMPAIGNS="mono-x1-knee mono-x2-knee arq-x2-knee mono-x1 mono-x2 arq-x2 arq-x2-reads"

latest() {
  ls -d "$RESULTS_DIR/arq-compare-$1"/*/ 2> /dev/null | sort | tail -n 1
}

results() {
  for CAMPAIGN in $CAMPAIGNS; do
    DIR="$(latest "$CAMPAIGN")"
    if [ -n "$DIR" ] && [ -f "$DIR/summary.md" ]; then
      echo "### arq-compare-$CAMPAIGN"
      echo
      echo "Raw results: \`${DIR#"$REPO_DIR"/}\`"
      echo
      sed -e '1,2d' -e 's/^## /#### /' -e 's/^# /#### /' "$DIR/summary.md"
      echo
    else
      echo "### arq-compare-$CAMPAIGN"
      echo
      echo "Not measured yet."
      echo
    fi
  done
}

BLOCK="$(mktemp)"
trap 'rm -f "$BLOCK"' EXIT
results > "$BLOCK"
awk -v begin="$BEGIN" -v end="$END" -v block="$BLOCK" '
  $0 == begin { print; while ((getline line < block) > 0) { print line }; skipping = 1; next }
  $0 == end { skipping = 0 }
  !skipping { print }
' "$DOC" > "$DOC.tmp"
mv "$DOC.tmp" "$DOC"
echo "Results written into $DOC"
