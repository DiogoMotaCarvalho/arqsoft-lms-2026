#!/bin/sh
set -eu

TRAFFIC_CSV="$1"
EVENTS="$2"

awk -F, '
  FNR == NR {
    split($0, words, " ")
    if (words[2] == "phase") {
      name = words[3]
      sub(/:$/, "", name)
      phases++
      phase_at[phases] = words[1]
      phase_name[phases] = name
    }
    next
  }
  FNR == 1 {
    for (i = 1; i <= NF; i++) {
      column[$i] = i
    }
    order[++names] = "before"
    for (p = 1; p <= phases; p++) {
      order[++names] = phase_name[p]
    }
  }
  FNR > 1 && ($column["metric_name"] == "http_reqs" || $column["metric_name"] == "http_req_failed") {
    t = $column["timestamp"]
    phase = "before"
    for (p = 1; p <= phases; p++) {
      if (t >= phase_at[p]) {
        phase = phase_name[p]
      }
    }
    group = phase == "before" || phase == "after" ? phase : "during"
    if ($column["metric_name"] == "http_reqs") {
      requests[phase]++
      requests[group "*"]++
      status[phase "," $column["status"]]++
    } else {
      failed[phase] += $column["metric_value"]
      failed[group "*"] += $column["metric_value"]
    }
  }
  END {
    printf "%-10s %9s %7s %8s  %s\n", "phase", "requests", "errors", "error%", "statuses"
    for (n = 1; n <= names; n++) {
      name = order[n]
      codes = ""
      for (key in status) {
        split(key, parts, ",")
        if (parts[1] == name) {
          codes = codes " " parts[2] "=" status[key]
        }
      }
      rate = requests[name] > 0 ? 100 * failed[name] / requests[name] : 0
      printf "%-10s %9d %7d %7.2f%% %s\n", name, requests[name], failed[name], rate, codes
    }
    split("before during after", groups, " ")
    for (g = 1; g <= 3; g++) {
      name = groups[g] "*"
      rate = requests[name] > 0 ? 100 * failed[name] / requests[name] : 0
      printf "%-10s %9d %7d %7.2f%%\n", name, requests[name], failed[name], rate
    }
  }
' "$EVENTS" "$TRAFFIC_CSV"
echo "Phases start at the 'phase' events of the events file (epoch s). Rows marked * group the steps, the promotion and the rollback as 'during'."
