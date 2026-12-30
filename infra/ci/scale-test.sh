#!/bin/sh
set -eu

CI_DIR="$(cd "$(dirname "$0")" && pwd)"
WORK_DIR="$(mktemp -d)"
trap 'rm -rf "$WORK_DIR"' EXIT
START=1800000000
FAILURES=0

mkdir -p "$WORK_DIR/bin"
cat > "$WORK_DIR/bin/docker" << 'EOF'
#!/bin/sh
case "$2" in
  inspect)
    cat "$REPLICAS_FILE"
    ;;
  scale)
    echo "${4#*=}" > "$REPLICAS_FILE"
    ;;
  *)
    exit 1
    ;;
esac
EOF
chmod +x "$WORK_DIR/bin/docker"
export PATH="$WORK_DIR/bin:$PATH"
export REPLICAS_FILE="$WORK_DIR/replicas"

points() {
  FROM="$1"
  TO="$2"
  RATE="$3"
  LATENCY="$4"
  awk -v from="$FROM" -v to="$TO" -v rate="$RATE" -v latency="$LATENCY" 'BEGIN {
    for (t = from; t < to; t++) {
      for (i = 0; i < rate; i++) {
        cmd = "date -u -r " t " +%Y-%m-%dT%H:%M:%S 2> /dev/null || date -u -d @" t " +%Y-%m-%dT%H:%M:%S"
        if (!(t in stamp)) { cmd | getline stamp[t]; close(cmd) }
        printf "{\"type\":\"Point\",\"metric\":\"http_req_duration\",\"data\":{\"time\":\"%s.%06dZ\",\"value\":%s,\"tags\":{\"phase\":\"load\"}}}\n", stamp[t], i, latency
        printf "{\"type\":\"Point\",\"metric\":\"http_reqs\",\"data\":{\"time\":\"%s.%06dZ\",\"value\":1,\"tags\":{\"phase\":\"load\"}}}\n", stamp[t], i
      }
    }
  }'
}

scenario() {
  NAME="$1"
  INITIAL="$2"
  EXPECTED="$3"
  echo "$INITIAL" > "$REPLICAS_FILE"
  SCALE_NOW="$4" TICKS="$5" Y=100 INTERVAL_SECONDS=10 WINDOW_LINES=1000000 \
    "$CI_DIR/scale.sh" test books "$WORK_DIR/$NAME.json" "$WORK_DIR/$NAME.log"
  ACTUAL="$(cat "$REPLICAS_FILE")"
  if [ "$ACTUAL" = "$EXPECTED" ]; then
    echo "ok   $NAME: $INITIAL -> $ACTUAL"
  else
    echo "FAIL $NAME: expected $EXPECTED, got $ACTUAL"
    sed 's/^/     /' "$WORK_DIR/$NAME.log"
    FAILURES=$((FAILURES + 1))
  fi
}

points "$START" $((START + 200)) 10 800 > "$WORK_DIR/up.json"
scenario up 2 3 $((START + 60)) 8

points "$START" $((START + 200)) 10 800 > "$WORK_DIR/short-spike.json"
points $((START + 200)) $((START + 400)) 10 100 >> "$WORK_DIR/short-spike.json"
scenario short-spike 2 2 $((START + 160)) 4

points "$START" $((START + 400)) 60 800 > "$WORK_DIR/max.json"
scenario max 4 4 $((START + 60)) 20

points "$START" $((START + 400)) 20 100 > "$WORK_DIR/down.json"
scenario down 3 2 $((START + 60)) 22

points "$START" $((START + 400)) 20 100 > "$WORK_DIR/down-early.json"
scenario down-early 3 3 $((START + 60)) 17

points "$START" $((START + 400)) 20 100 > "$WORK_DIR/min.json"
scenario min 2 2 $((START + 60)) 30

points "$START" $((START + 400)) 80 100 > "$WORK_DIR/steady.json"
scenario steady 3 3 $((START + 60)) 30

test "$FAILURES" -eq 0
