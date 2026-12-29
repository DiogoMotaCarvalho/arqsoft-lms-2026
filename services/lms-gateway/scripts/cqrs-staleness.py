#!/usr/bin/env python3
"""Measure the staleness of the CQRS read model of lms-lendings in the lms-arq stack.

Each round reads the lending count of one ISBN in GET /api/books/top5, creates a lending of
that ISBN through the gateway, and polls the report until the count grows by one. The time
from the 201 response (the write transaction has committed) to the first report that shows
the lending is the visible staleness. The time from the request start is also recorded as an
upper bound. The lending is then returned so that the copy and the reader quota are free for
the next round.
"""

import csv
import json
import os
import statistics
import subprocess
import sys
import time
import urllib.error
import urllib.request
from datetime import datetime, timezone

GATEWAY = os.environ.get("GATEWAY_URL", "http://localhost:" + os.environ.get("ARQ_PORT", "8100"))
ISBN = os.environ.get("STALENESS_ISBN", "")
ROUNDS = int(os.environ.get("STALENESS_ROUNDS", "30"))
POLL_SECONDS = float(os.environ.get("STALENESS_POLL_SECONDS", "0.02"))
TIMEOUT_SECONDS = float(os.environ.get("STALENESS_TIMEOUT_SECONDS", "60"))
REPO_DIR = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", "..", ".."))


def request(method, path, token=None, body=None, headers=None):
    data = json.dumps(body).encode() if body is not None else None
    req = urllib.request.Request(GATEWAY + path, data=data, method=method)
    req.add_header("Content-Type", "application/json")
    if token:
        req.add_header("Authorization", "Bearer " + token)
    for name, value in (headers or {}).items():
        req.add_header(name, value)
    try:
        with urllib.request.urlopen(req, timeout=30) as response:
            return response.status, dict(response.headers), response.read()
    except urllib.error.HTTPError as error:
        return error.code, dict(error.headers), error.read()


def login(username, password):
    status, headers, _ = request(
        "POST", "/api/public/login", body={"username": username, "password": password}
    )
    if status != 200:
        sys.exit(f"login of {username} failed with {status}")
    return headers["Authorization"].removeprefix("Bearer ")


def most_lent_isbn(token):
    _, _, body = request("GET", "/api/books/top5", token)
    items = json.loads(body)["items"]
    return items[0]["bookView"]["isbn"] if items else "9789720706386"


def lent_count(token):
    status, _, body = request("GET", "/api/books/top5", token)
    if status != 200:
        return None
    items = json.loads(body)["items"]
    return next((item["lendingCount"] for item in items if item["bookView"]["isbn"] == ISBN), 0)


def top5_is_full(token):
    _, _, body = request("GET", "/api/books/top5", token)
    return len(json.loads(body)["items"]) >= 5


def create_lending(token, reader_number):
    deadline = time.monotonic() + TIMEOUT_SECONDS
    while True:
        started = time.monotonic()
        status, headers, body = request(
            "POST", "/api/lendings", token, {"isbn": ISBN, "readerNumber": reader_number}
        )
        answered = time.monotonic()
        if status == 201:
            lending = json.loads(body)
            return lending["lendingNumber"], headers.get("ETag", '"0"'), started, answered
        if time.monotonic() > deadline:
            sys.exit(f"POST /api/lendings kept failing: {status} {body[:200]!r}")
        time.sleep(0.5)


def wait_visible(token, expected):
    deadline = time.monotonic() + TIMEOUT_SECONDS
    while time.monotonic() < deadline:
        count = lent_count(token)
        if count is not None and count >= expected:
            return time.monotonic()
        time.sleep(POLL_SECONDS)
    return None


def return_lending(token, lending_number, etag):
    status, _, _ = request(
        "PATCH",
        "/api/lendings/" + lending_number,
        token,
        {"commentary": "staleness"},
        {"If-Match": etag.strip('"')},
    )
    return status


def percentile(values, fraction):
    ordered = sorted(values)
    return ordered[min(len(ordered) - 1, int(round(fraction * (len(ordered) - 1))))]


def output_dir():
    commit = subprocess.run(
        ["git", "-C", REPO_DIR, "rev-parse", "--short", "HEAD"], capture_output=True, text=True
    ).stdout.strip()
    stamp = datetime.now(timezone.utc).strftime("%Y-%m-%dT%H%MZ")
    default = os.path.join(REPO_DIR, "performance", "results", "arq-cqrs-staleness", f"{stamp}-{commit}")
    path = os.environ.get("OUT_DIR", default)
    os.makedirs(path, exist_ok=True)
    return path


def main():
    out = output_dir()
    librarian = login("maria@gmail.com", "Mariaroberta!123")
    reader = login(
        os.environ.get("STALENESS_READER", "manuel@gmail.com"),
        os.environ.get("STALENESS_READER_PASSWORD", "Manuelino123!"),
    )
    global ISBN
    ISBN = ISBN or most_lent_isbn(librarian)
    _, _, body = request("GET", "/api/readers", reader)
    reader_number = json.loads(body)["readerNumber"]
    rows = []
    for round_number in range(1, ROUNDS + 1):
        before = lent_count(librarian) or 0
        if before == 0 and top5_is_full(librarian):
            sys.exit(f"{ISBN} is not in the top 5; set STALENESS_ISBN to a book of the top 5")
        lending_number, etag, started, answered = create_lending(librarian, reader_number)
        visible = wait_visible(librarian, before + 1)
        rows.append(
            {
                "round": round_number,
                "lendingNumber": lending_number,
                "fromResponseMs": None if visible is None else round((visible - answered) * 1000, 1),
                "fromRequestMs": None if visible is None else round((visible - started) * 1000, 1),
                "writeMs": round((answered - started) * 1000, 1),
                "returnStatus": return_lending(reader, lending_number, etag),
            }
        )
        print(json.dumps(rows[-1]), flush=True)
    with open(os.path.join(out, "staleness.csv"), "w", newline="") as handle:
        writer = csv.DictWriter(handle, fieldnames=list(rows[0].keys()))
        writer.writeheader()
        writer.writerows(rows)
    visible = [row["fromResponseMs"] for row in rows if row["fromResponseMs"] is not None]
    summary = {
        "gateway": GATEWAY,
        "isbn": ISBN,
        "rounds": ROUNDS,
        "visible": len(visible),
        "timedOut": ROUNDS - len(visible),
        "pollSeconds": POLL_SECONDS,
    }
    if visible:
        summary.update(
            {
                "minMs": min(visible),
                "p50Ms": statistics.median(visible),
                "p95Ms": percentile(visible, 0.95),
                "maxMs": max(visible),
                "meanMs": round(statistics.mean(visible), 1),
            }
        )
    with open(os.path.join(out, "summary.json"), "w") as handle:
        json.dump(summary, handle, indent=2)
    print(json.dumps(summary, indent=2))
    print("evidence in " + out)


if __name__ == "__main__":
    main()
