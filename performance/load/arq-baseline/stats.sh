#!/bin/sh
set -eu

OUT="$1"
INTERVAL="${STATS_INTERVAL:-5}"

echo "timestamp,container,cpu_percent,mem_usage,net_io,block_io,pids" > "$OUT"
while true; do
  NOW="$(date -u +%Y-%m-%dT%H:%M:%SZ)"
  docker stats --no-stream --format '{{.Name}},{{.CPUPerc}},{{.MemUsage}},{{.NetIO}},{{.BlockIO}},{{.PIDs}}' \
    | grep '^lms-mono_' | sed "s|^|$NOW,|" >> "$OUT" || true
  sleep "$INTERVAL"
done
