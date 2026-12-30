#!/bin/sh
set -eu

ACCESS_LOG="$1"
ROUTER="$2"

WORK_DIR="$(mktemp -d)"
trap 'rm -rf "$WORK_DIR"' EXIT

awk -v router="$ROUTER" '
  function field(name, value) {
    if (match($0, "\"" name "\":\"?[^\",}]*")) {
      value = substr($0, RSTART, RLENGTH)
      sub(/^"[^"]*":"?/, "", value)
    } else {
      value = ""
    }
    return value
  }
  field("RouterName") == router {
    print field("ServiceName"), field("DownstreamStatus"), field("Duration")
  }
' "$ACCESS_LOG" | sort -k1,1 -k3,3n > "$WORK_DIR/samples"

printf '%-28s %9s %7s %8s %9s\n' service requests errors error% p95_ms
awk '
  {
    count[$1]++
    duration[$1, count[$1]] = $3 / 1000000
    if ($2 >= 500 || $2 == 0) {
      errors[$1]++
    }
  }
  END {
    for (service in count) {
      n = count[service]
      rank = int(0.95 * n)
      if (rank < 0.95 * n) {
        rank++
      }
      printf "%-28s %9d %7d %7.2f%% %9.1f\n", service, n, errors[service], 100 * errors[service] / n, duration[service, rank]
    }
  }
' "$WORK_DIR/samples" | sort
