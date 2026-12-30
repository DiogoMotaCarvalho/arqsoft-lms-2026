#!/bin/sh
set -eu

HERE="$(cd "$(dirname "$0")" && pwd)"
WORK_DIR="$(mktemp -d)"
trap 'rm -rf "$WORK_DIR"' EXIT
START=1798000000

raw() {
  NAME="$1"
  OUTAGE_FROM="$2"
  OUTAGE_TO="$3"
  I=0
  while [ "$I" -lt 300 ]; do
    STAMP="$(date -u -r $((START + I)) +%Y-%m-%dT%H:%M:%S 2> /dev/null || date -u -d "@$((START + I))" +%Y-%m-%dT%H:%M:%S)"
    if [ "$I" -ge "$OUTAGE_FROM" ] && [ "$I" -lt "$OUTAGE_TO" ]; then
      VALUE=1
    else
      VALUE=0
    fi
    echo "{\"metric\":\"http_req_failed\",\"type\":\"Point\",\"data\":{\"time\":\"$STAMP.123456789Z\",\"value\":$VALUE,\"tags\":{\"name\":\"GET /api/books/{isbn}\",\"phase\":\"load\",\"status\":\"200\"}}}"
    I=$((I + 1))
  done | gzip > "$WORK_DIR/$NAME-raw.json.gz"
}

events() {
  cat > "$WORK_DIR/$1-events.txt" <<EVENTS
$START.000 clock-offset 0.000
$START.000 replicas 2
$START.000 image ghcr.io/x/lms-books@sha256:aaa
$START.500 healthy 2
$START.500 update-state $2
$((START + 60)).000 inject $1
EVENTS
  shift 2
  for LINE in "$@"; do
    echo "$LINE" >> "$WORK_DIR/$NAME-events.txt"
  done
}

expect() {
  ACTUAL="$(python3 "$HERE/analyze.py" "$1" "$WORK_DIR/$2-raw.json.gz" "$WORK_DIR/$2-events.txt" "${4:-}" | jq -r "$3")"
  if [ "$ACTUAL" = "$5" ]; then
    echo "PASS $2: $3 = $ACTUAL"
  else
    echo "FAIL $2: $3 = $ACTUAL, expected $5"
    exit 1
  fi
}

NAME=kill-ok
raw "$NAME" 61 63
events "$NAME" none "$((START + 61)).000 healthy 1" "$((START + 101)).000 healthy 2"
expect kill "$NAME" .longest_gap_seconds "" 3.0
expect kill "$NAME" .recovery_seconds "" 41.0
expect kill "$NAME" .failed "" 2
expect kill "$NAME" .verdict "" pass

NAME=kill-gap
raw "$NAME" 61 68
events "$NAME" none "$((START + 61)).000 healthy 1" "$((START + 101)).000 healthy 2"
expect kill "$NAME" .longest_gap_seconds "" 8.0
expect kill "$NAME" .verdict "" fail

NAME=kill-slow
raw "$NAME" 0 0
events "$NAME" none "$((START + 61)).000 healthy 1" "$((START + 131)).000 healthy 2"
expect kill "$NAME" .recovery_seconds "" 71.0
expect kill "$NAME" .verdict "" fail

NAME=update
raw "$NAME" 0 0
events "$NAME" completed "$((START + 61)).000 update-state updating" "$((START + 62)).000 healthy 3" "$((START + 100)).000 healthy 2" "$((START + 170)).000 update-state completed"
expect update "$NAME" .recovery_seconds "" 110.0
expect update "$NAME" .verdict "" pass

NAME=rollback
raw "$NAME" 0 0
events "$NAME" completed "$((START + 61)).000 update-state updating" "$((START + 62)).000 image ghcr.io/x/lms-books@sha256:bad" "$((START + 190)).000 update-state rollback_started" "$((START + 191)).000 image ghcr.io/x/lms-books@sha256:aaa" "$((START + 230)).000 update-state rollback_completed"
printf '# health logs\n{"Status":"unhealthy","FailingStreak":3,"Log":[]}\n' > "$WORK_DIR/$NAME-tasks.txt"
expect rollback "$NAME" .rollback_started_after_inject_seconds "$WORK_DIR/$NAME-tasks.txt" 130.0
expect rollback "$NAME" .image_restored "$WORK_DIR/$NAME-tasks.txt" true
expect rollback "$NAME" .max_failing_streak "$WORK_DIR/$NAME-tasks.txt" 3
expect rollback "$NAME" .verdict "$WORK_DIR/$NAME-tasks.txt" pass
expect rollback "$NAME" .verdict "" fail

echo "PASS: continuity analysis"
