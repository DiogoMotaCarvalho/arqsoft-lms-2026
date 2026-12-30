#!/bin/sh
set -eu

TRAFFIC_CSV="$1"
EVENTS="$2"

SWITCH_AT="$(awk '/ switch started: / { print $1; exit }' "$EVENTS")"
SETTLED_AT="$(awk '/ post-switch validation passed| switched back: / { print $1; exit }' "$EVENTS")"

awk -F, -v switch_at="${SWITCH_AT:-9999999999}" -v settled_at="${SETTLED_AT:-9999999999}" '
  NR == 1 {
    for (i = 1; i <= NF; i++) {
      column[$i] = i
    }
  }
  NR > 1 && ($column["metric_name"] == "http_reqs" || $column["metric_name"] == "http_req_failed") {
    t = $column["timestamp"]
    phase = t < switch_at ? "before" : (t < settled_at ? "during" : "after")
    if ($column["metric_name"] == "http_reqs") {
      requests[phase]++
      status[phase "," $column["status"]]++
    } else {
      failed[phase] += $column["metric_value"]
    }
  }
  END {
    printf "%-7s %9s %7s %8s  %s\n", "phase", "requests", "errors", "error%", "statuses"
    split("before during after", phases, " ")
    for (p = 1; p <= 3; p++) {
      name = phases[p]
      codes = ""
      for (key in status) {
        split(key, parts, ",")
        if (parts[1] == name) {
          codes = codes " " parts[2] "=" status[key]
        }
      }
      rate = requests[name] > 0 ? 100 * failed[name] / requests[name] : 0
      printf "%-7s %9d %7d %7.2f%% %s\n", name, requests[name], failed[name], rate, codes
    }
  }
' "$TRAFFIC_CSV"
echo "switch at (epoch s): ${SWITCH_AT:-none}; post-switch validation ended at (epoch s): ${SETTLED_AT:-none}"
