#!/bin/sh
set -eu

BEFORE="$("$(dirname "$0")/clock.sh")"
ENGINE="$(docker info --format '{{.SystemTime}}')"
AFTER="$("$(dirname "$0")/clock.sh")"
python3 - "$BEFORE" "$ENGINE" "$AFTER" <<'PY'
import re
import sys
from datetime import datetime

before, engine, after = sys.argv[1:]
stamp = re.sub(r'(\.\d{6})\d+', r'\1', engine).replace('Z', '+00:00')
print('%.3f' % (datetime.fromisoformat(stamp).timestamp() - (float(before) + float(after)) / 2))
PY
