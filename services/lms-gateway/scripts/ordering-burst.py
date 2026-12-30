#!/usr/bin/env python3
"""Creates and immediately returns lendings through the gateway of lms-arq, then checks
that no copy is left LENT without an active lending (lms-books and the copy replica of
lms-lendings). Output: OUT_DIR (default docs/arqsoft/raw/39-messaging/<date>-<sha>-ordering/)."""

import json
import os
import random
import subprocess
import sys
import threading
import time
import urllib.error
import urllib.request
from datetime import datetime, timezone

GATEWAY = os.environ.get("GATEWAY_URL", "http://localhost:" + os.environ.get("ARQ_PORT", "8100"))
PAIRS = int(os.environ.get("ORDERING_PAIRS", "200"))
WORKERS = int(os.environ.get("ORDERING_WORKERS", "8"))
BOOKS = int(os.environ.get("ORDERING_BOOKS", "1000"))
SETTLE_SECONDS = int(os.environ.get("ORDERING_SETTLE_SECONDS", "30"))
PASSWORD = "Ordering39!pass"
STACK = "lms-arq"
REPO_DIR = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", "..", ".."))


def request(method, path, token=None, body=None, headers=None):
    data = None if body is None else json.dumps(body).encode()
    req = urllib.request.Request(GATEWAY + path, data=data, method=method)
    req.add_header("Content-Type", "application/json")
    if token:
        req.add_header("Authorization", token)
    for name, value in (headers or {}).items():
        req.add_header(name, value)
    try:
        with urllib.request.urlopen(req, timeout=30) as response:
            return response.status, response.read(), response.headers
    except urllib.error.HTTPError as error:
        return error.code, error.read(), error.headers


def login(username, password):
    status, _, headers = request("POST", "/api/public/login", body={"username": username, "password": password})
    return "Bearer " + headers["Authorization"] if status == 200 else None


def isbn(index):
    body = "978" + str(100000000 + index)[-9:]
    total = sum(int(body[i]) * (1 if i % 2 == 0 else 3) for i in range(12))
    return body + str((10 - total % 10) % 10)


def register(run_id, index):
    username = f"ordering-{index}-{run_id}@example.org"
    output = subprocess.run(
        ["curl", "-s", "-F", f"username={username}", "-F", f"password={PASSWORD}", "-F", "fullName=Ordering Reader",
         "-F", "birthDate=2000-01-01", "-F", "phoneNumber=912345678", "-F", "gdpr=true", GATEWAY + "/api/readers"],
        capture_output=True, text=True).stdout
    return {"username": username, "number": json.loads(output)["readerNumber"]}


def lend(librarian, reader):
    status, body, _ = request("POST", "/api/lendings", librarian,
                              {"isbn": isbn(random.randint(1, BOOKS)), "readerNumber": reader["number"]})
    return json.loads(body)["lendingNumber"] if status == 201 else None


def give_back(reader, number):
    status, _, _ = request("PATCH", f"/api/lendings/{number}", reader["token"], {"commentary": "ordering"},
                           {"If-Match": "0"})
    return status


def ready(librarian, reader):
    deadline = time.time() + 120
    while time.time() < deadline:
        reader["token"] = login(reader["username"], PASSWORD)
        number = lend(librarian, reader) if reader["token"] else None
        if number:
            give_back(reader, number)
            return True
        time.sleep(1)
    return False


def worker(librarian, reader, pairs, results, lock):
    for _ in range(pairs):
        number = None
        attempts = 0
        while number is None and attempts < 20:
            number = lend(librarian, reader)
            attempts += 1
        status = give_back(reader, number) if number else None
        with lock:
            results.append({"reader": reader["number"], "lending": number, "returnStatus": status})


def sql(container, database, query):
    container_id = subprocess.run(["docker", "ps", "-q", "-f", f"name={STACK}_{container}"],
                                  capture_output=True, text=True).stdout.split()[0]
    return subprocess.run(["docker", "exec", container_id, "psql", "-U", "lms", "-d", database, "-At", "-c", query],
                          capture_output=True, text=True).stdout.split()


def main():
    commit = subprocess.run(["git", "-C", REPO_DIR, "rev-parse", "--short", "HEAD"], capture_output=True,
                            text=True).stdout.strip()
    out_dir = os.environ.get("OUT_DIR", os.path.join(
        REPO_DIR, "docs", "arqsoft", "raw", "39-messaging",
        f"{datetime.now(timezone.utc):%Y-%m-%d}-{commit}-ordering"))
    os.makedirs(out_dir, exist_ok=True)
    librarian = login("maria@gmail.com", "Mariaroberta!123")
    run_id = int(time.time())
    readers = [register(run_id, i) for i in range(WORKERS)]
    readers = [reader for reader in readers if ready(librarian, reader)]
    results = []
    lock = threading.Lock()
    started = time.time()
    threads = [threading.Thread(target=worker, args=(librarian, reader, PAIRS // len(readers), results, lock))
               for reader in readers]
    for thread in threads:
        thread.start()
    for thread in threads:
        thread.join()
    burst_seconds = round(time.time() - started, 1)
    time.sleep(SETTLE_SECONDS)
    active = set(sql("lendings-db", "lendings", "SELECT copy_id FROM lending WHERE returned_date IS NULL"))
    lent_books = set(sql("books-db", "books", "SELECT copy_id FROM book_copy WHERE status = 'LENT'"))
    lent_replica = set(sql("lendings-db", "lendings", "SELECT copy_id FROM copy_replica WHERE status = 'LENT'"))
    summary = {
        "gateway": GATEWAY,
        "readers": len(readers),
        "pairs": len(results),
        "created": sum(1 for result in results if result["lending"]),
        "returned": sum(1 for result in results if result["returnStatus"] == 200),
        "burstSeconds": burst_seconds,
        "settleSeconds": SETTLE_SECONDS,
        "activeLendings": sorted(active),
        "lentInBooksWithoutActiveLending": sorted(lent_books - active),
        "lentInReplicaWithoutActiveLending": sorted(lent_replica - active),
        "activeLendingsNotLentInBooks": sorted(active - lent_books),
    }
    with open(os.path.join(out_dir, "pairs.json"), "w") as file:
        json.dump(results, file, indent=1)
    with open(os.path.join(out_dir, "summary.json"), "w") as file:
        json.dump(summary, file, indent=2)
    print(json.dumps(summary, indent=2))
    print("evidence in " + out_dir)
    consistent = not (summary["lentInBooksWithoutActiveLending"] or summary["lentInReplicaWithoutActiveLending"])
    sys.exit(0 if consistent and summary["returned"] == summary["pairs"] else 1)


if __name__ == "__main__":
    main()
