import gzip
import json
import sys
from datetime import datetime


def ts(s):
    head, _, frac = s.rstrip("Z").partition(".")
    return datetime.strptime(head, "%Y-%m-%dT%H:%M:%S").timestamp() + (float("0." + frac[:6]) if frac else 0.0)


def p95(values):
    if not values:
        return float("nan")
    v = sorted(values)
    return v[min(len(v) - 1, int(round(0.95 * (len(v) - 1))))]


WINDOWS = ((120, 420, "hold 120-420 s"), (120, 240, "hold 120-240 s"), (240, 420, "hold 240-420 s"))

for path in sys.argv[1:]:
    points = []
    with gzip.open(path, "rt") as f:
        for line in f:
            if '"http_req_duration"' not in line or '"Point"' not in line:
                continue
            d = json.loads(line)["data"]
            if d["tags"].get("phase") != "load":
                continue
            points.append((ts(d["time"]), d["value"], d["tags"].get("status", "")))
    t0 = min(p[0] for p in points)
    print(path)
    for lo, hi, name in WINDOWS:
        sel = [p for p in points if lo <= p[0] - t0 < hi]
        errors = sum(1 for p in sel if p[2] != "200")
        print("  %-15s n=%6d rate=%6.1f/s p95=%7.0f ms errors=%.2f %%" % (
            name, len(sel), len(sel) / (hi - lo), p95([p[1] for p in sel]), 100.0 * errors / max(1, len(sel))))
