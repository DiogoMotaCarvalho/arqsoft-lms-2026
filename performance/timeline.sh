#!/bin/sh
set -eu

RAW="$1"
BUCKET_SECONDS="${2:-30}"

gzip -dc "$RAW" \
  | grep '"type":"Point"' \
  | grep '"phase":"load"' \
  | grep -E '"metric":"(http_req_duration|http_req_failed)"' \
  | jq -c '{m: .metric, v: .data.value, at: (.data.time | sub("\\.[0-9]+"; "") | sub("[+-][0-9]{2}:[0-9]{2}$|Z$"; "Z") | fromdateiso8601)}' \
  | jq -s -r --argjson bucket "$BUCKET_SECONDS" '
      (map(.at) | min) as $t0
      | group_by(((.at - $t0) / $bucket) | floor)
      | map(
          (map(select(.m == "http_req_duration") | .v) | sort) as $d
          | (map(select(.m == "http_req_failed") | .v)) as $f
          | [ (((.[0].at - $t0) / $bucket | floor) * $bucket),
              ($d | length) / $bucket,
              (if ($d | length) > 0 then $d[(($d | length) * 0.95 | floor | if . >= ($d | length) then . - 1 else . end)] else 0 end),
              (if ($f | length) > 0 then ($f | add) / ($f | length) * 100 else 0 end) ]
        )
      | .[]
      | "\(.[0]) \(.[1] * 100 | round / 100) \(.[2] * 100 | round / 100) \(.[3] * 100 | round / 100)"'
