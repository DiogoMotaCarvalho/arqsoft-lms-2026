#!/bin/sh
set -eu

RAW="$1"
KEPT="$RAW.kept"

gzip -dc "$RAW" | grep -E '"metric":"(http_req_duration|http_req_failed|http_reqs)"' | gzip > "$KEPT"
mv "$KEPT" "$RAW"
