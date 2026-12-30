#!/bin/sh
set -eu

TRAFFIC_CSV="$1"
FROM="$2"
TO="$3"

WORK_DIR="$(mktemp -d)"
trap 'rm -rf "$WORK_DIR"' EXIT

awk -F, -v from="$FROM" -v to="$TO" -v durations="$WORK_DIR/durations" '
  FNR == 1 {
    for (i = 1; i <= NF; i++) {
      column[$i] = i
    }
  }
  FNR > 1 && $column["name"] == "summary" && $column["timestamp"] >= from && $column["timestamp"] < to {
    if ($column["metric_name"] == "http_reqs") {
      requests++
      code = $column["status"]
      user = $column["extra_tags"]
      sub(/^.*user=/, "", user)
      sub(/&.*$/, "", user)
      users[user] = 1
      if (code == 200) {
        exposed++
        exposed_users[user] = 1
      } else if (code == 404) {
        hidden++
      } else {
        errors++
      }
    } else if ($column["metric_name"] == "http_req_duration") {
      print $column["metric_value"] > durations
    }
  }
  END {
    for (u in users) {
      user_count++
    }
    for (u in exposed_users) {
      exposed_user_count++
    }
    printf "requests=%d status200=%d status404=%d errors=%d error%%=%.2f exposed%%=%.1f users=%d exposed_users=%d",
      requests, exposed, hidden, errors, (requests > 0 ? 100 * errors / requests : 0),
      (requests > 0 ? 100 * exposed / requests : 0), user_count, exposed_user_count
  }
' "$TRAFFIC_CSV"
touch "$WORK_DIR/durations"
sort -n "$WORK_DIR/durations" | awk '
  {
    value[NR] = $1
  }
  END {
    index95 = int(NR * 0.95 + 0.999999)
    printf " p95_ms=%.1f\n", (NR > 0 ? value[index95] : 0)
  }
'
