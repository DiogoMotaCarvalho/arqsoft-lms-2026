#!/bin/sh

STACK="lms-arq"
HERE="$(cd "$(dirname "$0")" && pwd)"
REPO_DIR="$(cd "$HERE/../../.." && pwd)"
LOAD_DIR="$REPO_DIR/performance/load/arq-avail"
K6_IMAGE="grafana/k6:0.54.0@sha256:1f40432b1cbe7234e977f96c362c9bc550a2d2b583d014dd8669fe40d3e9e755"
GATEWAY_URL="${GATEWAY_URL:-http://localhost:${ARQ_PORT:-8100}}"
MIN_FREE_GB="${MIN_FREE_GB:-15}"
STATS_INTERVAL="${STATS_INTERVAL:-5}"
Y="${Y:?Set Y to the lms-arq capacity knee of #45 in requests per second}"

result_dir() {
  echo "$REPO_DIR/performance/results/$1/$(date -u +%Y-%m-%d)-$(git -C "$REPO_DIR" rev-parse --short HEAD)"
}

check_disk() {
  FREE_GB="$(df -Pk "$REPO_DIR" | awk 'NR == 2 { print int($4 / 1048576) }')"
  if [ "$FREE_GB" -ge "$MIN_FREE_GB" ]; then
    echo "Free disk: $FREE_GB GB"
  else
    echo "Free disk $FREE_GB GB is below $MIN_FREE_GB GB: abort" >&2
    exit 1
  fi
}

absolute_out() {
  mkdir -p "$OUT"
  OUT="$(cd "$OUT" && pwd)"
}

mark() {
  echo "$(date -u +%Y-%m-%dT%H:%M:%S.000Z) $1" >> "$OUT/events.log"
}

sample_stats() {
  echo "timestamp,container,cpu_percent,mem_usage,net_io,block_io,pids" > "$1"
  while true; do
    NOW="$(date -u +%Y-%m-%dT%H:%M:%SZ)"
    docker stats --no-stream --format '{{.Name}},{{.CPUPerc}},{{.MemUsage}},{{.NetIO}},{{.BlockIO}},{{.PIDs}}' \
      | grep "^${STACK}_" | sed "s|^|$NOW,|" >> "$1" || true
    sleep "$STATS_INTERVAL"
  done
}

configured_replicas() {
  docker service inspect --format '{{.Spec.Mode.Replicated.Replicas}}' "${STACK}_$1"
}

healthy_replicas() {
  docker ps --filter "label=com.docker.swarm.service.name=${STACK}_$1" --filter health=healthy -q | wc -l | tr -d ' '
}

record_stack() {
  {
    echo "date: $(date -u +%Y-%m-%dT%H:%M:%SZ)"
    echo "repository commit: $(git -C "$REPO_DIR" rev-parse HEAD)"
    echo "k6 image: $K6_IMAGE"
    echo "Y: $Y"
    echo "login share: ${LOGIN_SHARE:-0}"
    docker service ls --filter "name=${STACK}_" --format 'service: {{.Name}} {{.Replicas}} {{.Image}}'
  } > "$OUT/stack.txt"
}

start_k6() {
  K6_PROFILE="$1"
  set -- docker run --rm --network host -v "$LOAD_DIR:/scripts:ro" -v "$OUT:/out" \
    -e "BASE_URL=$GATEWAY_URL" -e "Y=$Y" -e "PROFILE=$1" -e "DURATION_SECONDS=${2:-240}" -e "LOGIN_SHARE=${LOGIN_SHARE:-0}" \
    "$K6_IMAGE" run --quiet --summary-export /out/summary.json --out json=/out/raw.json /scripts/mix.js
  echo "$*" > "$OUT/command.txt"
  mark "k6 start profile=$K6_PROFILE"
  "$@" > "$OUT/k6.log" 2>&1 &
  K6_PID=$!
}

wait_for_load() {
  until grep -q '"phase":"load"' "$OUT/raw.json" 2> /dev/null || ! kill -0 "$K6_PID" 2> /dev/null; do
    sleep 1
  done
  if kill -0 "$K6_PID" 2> /dev/null; then
    mark "load started"
  else
    mark "k6 ended before the load phase"
    exit 1
  fi
}

finish_k6() {
  wait "$K6_PID" || mark "k6 exited with $?"
  mark "k6 end"
}

compress_raw() {
  gzip -f "$OUT/raw.json"
}
