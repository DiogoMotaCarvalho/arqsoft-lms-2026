#!/bin/sh
set -eu

STACK="${CANARY_ROUTER_TEST_STACK:-lms-canary-router-test}"
STACK_DIR="$(cd "$(dirname "$0")" && pwd)"
CI_DIR="$(cd "$STACK_DIR/../ci" && pwd)"
OUT_DIR="${1:-target/canary-router-test}"
REQUESTS="${CANARY_ROUTER_TEST_REQUESTS:-400}"
WORK_DIR="$(mktemp -d)"
trap 'docker stack rm "$STACK" > /dev/null 2>&1 || true; rm -rf "$WORK_DIR"' EXIT

export STACK STACK_NAME="$STACK" BOOKS_PORT=18181 BOOKS_TEST_PORT=18183

cat > "$WORK_DIR/apps.yml" <<'YAML'
services:
  lms-books:
    image: traefik/whoami:v1.10.3@sha256:43a68d10b9dfcfc3ffbfe4dd42100dc9aeaf29b3a5636c856337a5940f1b4f1c
    command: ["--name", "lms-books"]
    networks:
      - edge
    deploy:
      replicas: 2
      labels:
        traefik.enable: "true"
        traefik.http.services.lms-books.loadbalancer.server.port: "80"
  lms-books-canary:
    image: traefik/whoami:v1.10.3@sha256:43a68d10b9dfcfc3ffbfe4dd42100dc9aeaf29b3a5636c856337a5940f1b4f1c
    command: ["--name", "lms-books-canary"]
    networks:
      - edge
    deploy:
      replicas: 1
      labels:
        traefik.enable: "true"
        traefik.http.services.lms-books-canary.loadbalancer.server.port: "80"
YAML

routes() {
  cat > "$WORK_DIR/routes.yml" <<YAML
http:
  routers:
    books:
      entryPoints: [books]
      rule: PathPrefix(\`/\`)
      service: books-canary-$1@file
  services:
    books-canary-$1:
      weighted:
        services:
          - name: lms-books@swarm
            weight: $((100 - $1))
          - name: lms-books-canary@swarm
            weight: $1
YAML
}

name_on() {
  curl -fsS --max-time 5 "http://localhost:$BOOKS_PORT/" 2> /dev/null | sed -n 's/^Name: //p'
}

wait_up() {
  ELAPSED=0
  while [ -z "$(name_on)" ] && [ "$ELAPSED" -lt 120 ]; do
    sleep 2
    ELAPSED=$((ELAPSED + 2))
  done
  echo "Port $BOOKS_PORT serves $(name_on) after ${ELAPSED}s"
}

access_lines() {
  STACK="$STACK" sh "$CI_DIR/router.sh" test log-lines
}

measure() {
  routes "$1"
  STACK="$STACK" sh "$CI_DIR/router.sh" test apply "$WORK_DIR/routes.yml"
  STACK="$STACK" sh "$CI_DIR/router.sh" test wait books "books-canary-$1@file"
  FROM="$(access_lines)"
  I=0
  while [ "$I" -lt "$REQUESTS" ]; do
    name_on
    I=$((I + 1))
  done > "$WORK_DIR/names"
  CANARY="$(grep -c '^lms-books-canary$' "$WORK_DIR/names" || true)"
  echo "Weight $1%: $CANARY of $REQUESTS responses from lms-books-canary"
  STACK="$STACK" sh "$CI_DIR/router.sh" test log-since "$FROM" > "$WORK_DIR/access.json"
  sh "$CI_DIR/canary-metrics.sh" "$WORK_DIR/access.json" books@file
  LOGGED="$(grep -c '"ServiceName":"lms-books-canary@swarm"' "$WORK_DIR/access.json" || true)"
  if [ "$LOGGED" -eq "$CANARY" ] && [ "$CANARY" -gt 0 ]; then
    echo "PASS: the access log attributes $LOGGED requests to lms-books-canary@swarm"
  else
    echo "FAIL: the access log attributes $LOGGED requests to lms-books-canary@swarm, the responses $CANARY"
    return 1
  fi
}

mkdir -p "$OUT_DIR"
docker volume rm "${STACK}_traefik-dynamic" > /dev/null 2>&1 || true
{
  echo "1. Deploy Traefik with the default routes, lms-books x2 and lms-books-canary x1"
  docker stack deploy --detach=true -c "$STACK_DIR/traefik.yml" -c "$WORK_DIR/apps.yml" "$STACK" > /dev/null
  wait_up
  echo "2. Weighted routes 10%, 50% and 100% to the canary"
  measure 10
  measure 50
  measure 100
  echo "Canary router test passed"
} 2>&1 | tee "$OUT_DIR/canary-router-test.txt"
grep -q "Canary router test passed" "$OUT_DIR/canary-router-test.txt"
