#!/bin/sh
set -eu

STACK="${TRAEFIK_TEST_STACK:-lms-traefik-test}"
STACK_DIR="$(cd "$(dirname "$0")" && pwd)"
CI_DIR="$(cd "$STACK_DIR/../ci" && pwd)"
OUT_DIR="${1:-target/traefik-test}"
WORK_DIR="$(mktemp -d)"
trap 'docker stack rm "$STACK" > /dev/null 2>&1 || true; rm -rf "$WORK_DIR"' EXIT

export STACK STACK_NAME="$STACK" BOOKS_PORT=18081 BOOKS_TEST_PORT=18083

cat > "$WORK_DIR/apps.yml" <<'YAML'
services:
  lms-books:
    image: traefik/whoami:v1.10.3@sha256:43a68d10b9dfcfc3ffbfe4dd42100dc9aeaf29b3a5636c856337a5940f1b4f1c
    command: ["--name", "lms-books"]
    networks:
      - edge
    deploy:
      replicas: 1
      labels:
        traefik.enable: "true"
        traefik.http.services.lms-books.loadbalancer.server.port: "80"
  other:
    image: traefik/whoami:v1.10.3@sha256:43a68d10b9dfcfc3ffbfe4dd42100dc9aeaf29b3a5636c856337a5940f1b4f1c
    command: ["--name", "other"]
    networks:
      - edge
    deploy:
      replicas: 1
      labels:
        traefik.enable: "true"
        traefik.http.services.other.loadbalancer.server.port: "80"
YAML

cat > "$WORK_DIR/routes.yml" <<'YAML'
http:
  routers:
    books:
      entryPoints: [books]
      rule: PathPrefix(`/`)
      service: other@swarm
    books-test:
      entryPoints: [books-test]
      rule: PathPrefix(`/`)
      service: lms-books@swarm
YAML

name_on() {
  curl -fsS --max-time 5 "http://localhost:$1/" 2> /dev/null | sed -n 's/^Name: //p'
}

wait_name() {
  ELAPSED=0
  while [ "$(name_on "$1")" != "$2" ] && [ "$ELAPSED" -lt 120 ]; do
    sleep 2
    ELAPSED=$((ELAPSED + 2))
  done
  if [ "$(name_on "$1")" = "$2" ]; then
    echo "PASS: port $1 serves $2"
  else
    echo "FAIL: port $1 serves '$(name_on "$1")', expected $2"
    return 1
  fi
}

mkdir -p "$OUT_DIR"
docker volume rm "${STACK}_traefik-dynamic" > /dev/null 2>&1 || true
{
  echo "1. Deploy Traefik with the default routes and two backends"
  docker stack deploy --detach=true -c "$STACK_DIR/traefik.yml" -c "$WORK_DIR/apps.yml" "$STACK" > /dev/null
  wait_name "$BOOKS_PORT" lms-books
  STACK="$STACK" sh "$CI_DIR/router.sh" test show
  echo "2. Apply routes: books -> other, books-test -> lms-books"
  STACK="$STACK" sh "$CI_DIR/router.sh" test apply "$WORK_DIR/routes.yml"
  STACK="$STACK" sh "$CI_DIR/router.sh" test wait books other@swarm
  wait_name "$BOOKS_PORT" other
  wait_name "$BOOKS_TEST_PORT" lms-books
  echo "3. Restart Traefik: the applied routes survive"
  docker service update --force --detach=false "${STACK}_traefik" > /dev/null
  wait_name "$BOOKS_PORT" other
  echo "Traefik test passed"
} 2>&1 | tee "$OUT_DIR/traefik-test.txt"
grep -q "Traefik test passed" "$OUT_DIR/traefik-test.txt"
