#!/bin/sh
set -eu

RAW="$1"
BUCKET_SECONDS="${2:-30}"

WORK_DIR="$(mktemp -d)"
trap 'rm -rf "$WORK_DIR"' EXIT

points() {
  gzip -dc "$RAW" \
    | grep '"phase":"load"' \
    | sed -E -n 's/.*"metric":"(http_req_duration|http_req_failed)".*"time":"[0-9-]+T([0-9]{2}):([0-9]{2}):([0-9]{2})[^"]*","value":([0-9.e+-]*).*/\1 \2 \3 \4 \5/p' \
    | awk -v bucket="$BUCKET_SECONDS" '
        {
          t = $2 * 3600 + $3 * 60 + $4
          if (t0 == "") {
            t0 = t
          }
          else if (t < t0) {
            t += 86400
          }
          else {
            t += 0
          }
          print $1, int((t - t0) / bucket), $5
        }'
}

points > "$WORK_DIR/points"

awk '$1 == "http_req_duration" { print $2, $3 }' "$WORK_DIR/points" \
  | sort -k1,1n -k2,2g \
  | awk '
      { b[NR] = $1; v[NR] = $2; c[$1]++ }
      END {
        for (i = 1; i <= NR; i++) {
          seen[b[i]]++
          if (seen[b[i]] == (int(c[b[i]] * 0.95) + 1 > c[b[i]] ? c[b[i]] : int(c[b[i]] * 0.95) + 1)) {
            print b[i], v[i]
          }
          else {
            seen[b[i]] += 0
          }
        }
      }' > "$WORK_DIR/p95"

awk -v bucket="$BUCKET_SECONDS" '
    NR == FNR {
      p[$1] = $2
      next
    }
    $1 == "http_req_duration" {
      n[$2]++
      if ($2 > last) {
        last = $2
      }
      else {
        last += 0
      }
    }
    $1 == "http_req_failed" {
      f[$2] += $3
      m[$2]++
    }
    END {
      for (i = 0; i <= last; i++) {
        printf "%d %.2f %.2f %.2f\n", i * bucket, n[i] / bucket, p[i], (m[i] > 0 ? f[i] / m[i] * 100 : 0)
      }
    }' "$WORK_DIR/p95" "$WORK_DIR/points"
