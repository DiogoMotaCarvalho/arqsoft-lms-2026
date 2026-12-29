#!/bin/sh
set -eu

RAW="$1"
KEPT="$RAW.kept"

gzip -dc "$RAW" \
  | grep -E '"metric":"(http_req_duration|http_req_failed)","type":"Point"' \
  | sed -E 's/^(\{"metric":"[a-z_]+","type":"Point","data":\{"time":"[^"]*","value":[^,]*,"tags":\{).*("name":"[^"]*").*("phase":"[a-z]+").*("status":"[0-9]*").*$/\1\2,\3,\4}}}/' \
  | gzip > "$KEPT"
mv "$KEPT" "$RAW"
