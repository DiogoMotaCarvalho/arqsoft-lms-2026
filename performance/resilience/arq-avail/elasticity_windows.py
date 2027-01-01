import gzip
import json
import re
import sys
from datetime import datetime, timedelta


def ts(s):
    s = s.rstrip("Z")
    if "." in s:
        head, frac = s.split(".")
        s = head + "." + frac[:6]
        return datetime.strptime(s, "%Y-%m-%dT%H:%M:%S.%f")
    return datetime.strptime(s, "%Y-%m-%dT%H:%M:%S")


def p(values, q):
    if not values:
        return float("nan")
    v = sorted(values)
    return v[min(len(v) - 1, int(round(q * (len(v) - 1))))]


def windows(run):
    ups = []
    downs = []
    for line in open(run + "/scale.log"):
        m = re.match(r"(\S+) scale \S+ from (\d) to (\d)", line)
        if m:
            t = ts(m.group(1))
            if int(m.group(3)) > int(m.group(2)):
                ups.append(t)
            else:
                downs.append(t)
    start = None
    for line in open(run + "/events.log"):
        if "load started" in line:
            start = ts(line.split()[0])
    peak_end = start + timedelta(seconds=450)
    return start, ups, downs, peak_end


def collect(run, lo, hi):
    out = {"all": ([], [0, 0]), "login": ([], [0, 0])}
    with gzip.open(run + "/raw.json.gz", "rt") as f:
        for line in f:
            if '"http_req_duration"' not in line or '"Point"' not in line:
                continue
            d = json.loads(line)["data"]
            tags = d["tags"]
            if tags.get("path") == "setup":
                continue
            t = ts(d["time"])
            if t < lo or t >= hi:
                continue
            failed = tags.get("expected_response") != "true"
            for key in ("all", tags.get("path")):
                if key in out:
                    out[key][0].append(d["value"])
                    out[key][1][0] += 1
                    out[key][1][1] += 1 if failed else 0
    return {k: (len(v[0]), p(v[0], 0.95), 100.0 * v[1][1] / max(1, v[1][0])) for k, v in out.items()}


for run in sys.argv[1:]:
    start, ups, downs, peak_end = windows(run)
    before = collect(run, start + timedelta(seconds=60), ups[0])
    after = collect(run, ups[-1] + timedelta(seconds=60), min(peak_end, downs[0] if downs else peak_end))
    print(run)
    print("  scale-ups", [u.strftime("%H:%M:%S") for u in ups], "first scale-up at", int((ups[0] - start).total_seconds()), "s")
    for name, w in (("before (load+60 s .. first scale-up)", before), ("after (last scale-up+60 s .. end of peak)", after)):
        print("  " + name)
        for k, (n, p95, err) in w.items():
            print("    %-6s n=%d p95=%.0f ms errors=%.2f %%" % (k, n, p95, err))
