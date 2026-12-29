#!/bin/sh
set -eu

STATS="$1"
SERVICE_PREFIX="$2"

awk -F, -v prefix="$SERVICE_PREFIX" '
  function mebibytes(usage,    parts, value) {
    split(usage, parts, " / ")
    value = parts[1]
    if (value ~ /GiB$/) {
      return value * 1024
    }
    else if (value ~ /KiB$/) {
      return value / 1024
    }
    else {
      return value + 0
    }
  }
  NR > 1 && index($2, prefix) == 1 {
    minute = substr($1, 1, 16)
    if (!(minute in samples)) {
      order[++n] = minute
    }
    if (!((minute, $1) in seen)) {
      seen[minute, $1] = 1
      samples[minute]++
    }
    cpu[minute] += $3 + 0
    mem[minute] += mebibytes($4)
    containers[minute]++
  }
  END {
    print "| Minute (UTC) | Containers | CPU (%) | Memory (MiB) |"
    print "|---|---|---|---|"
    for (i = 1; i <= n; i++) {
      m = order[i]
      k = samples[m]
      printf "| %s | %.1f | %.1f | %.0f |\n", substr(m, 12), containers[m] / k, cpu[m] / k, mem[m] / k
    }
  }' "$STATS"
