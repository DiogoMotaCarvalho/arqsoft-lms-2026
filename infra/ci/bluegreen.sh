#!/bin/sh
set -eu

ENV_NAME="$1"
COMMIT="$2"
OUT_DIR="${3:-target/deploy/$ENV_NAME}"

STACK="${STACK:-lms-$ENV_NAME}"
CI_DIR="$(cd "$(dirname "$0")" && pwd)"
ENV_FILE="$CI_DIR/../stack/env/$ENV_NAME.env"
HOST="${DEPLOY_HOST:-localhost}"
SMOKE_USER="${SMOKE_USER:-maria@gmail.com}"
SMOKE_PASSWORD="${SMOKE_PASSWORD:-Mariaroberta!123}"
SMOKE_ISBN="${SMOKE_ISBN:-9789720706386}"
STABLE_SECONDS="${BLUEGREEN_STABLE_SECONDS:-120}"
VALIDATION_RATE="${BLUEGREEN_VALIDATION_RATE:-10}"
VALIDATION_DURATION="${BLUEGREEN_VALIDATION_DURATION:-30s}"
TRAFFIC_RATE="${BLUEGREEN_TRAFFIC_RATE:-}"
HEALTHY_TIMEOUT_SECONDS="${BLUEGREEN_HEALTHY_TIMEOUT_SECONDS:-180}"
K6_IMAGE="grafana/k6:0.54.0@sha256:1f40432b1cbe7234e977f96c362c9bc550a2d2b583d014dd8669fe40d3e9e755"
TRAFFIC_CONTAINER="k6-bluegreen-traffic-$ENV_NAME-$$"

WORK_DIR="$(mktemp -d)"
trap 'k6_docker rm -f "$TRAFFIC_CONTAINER" > /dev/null 2>&1 || true; rm -rf "$WORK_DIR"' EXIT

if [ -f "$ENV_FILE" ]; then
  . "$ENV_FILE"
else
  echo "Unknown environment $ENV_NAME: $ENV_FILE does not exist"
  exit 1
fi

k6_docker() {
  if [ "${K6_LOCAL:-no}" = yes ]; then
    env -u DOCKER_HOST docker "$@"
  else
    docker "$@"
  fi
}

k6_network() {
  if [ "${K6_LOCAL:-no}" = yes ]; then
    echo "--network ${K6_NETWORK:-lms-ci} --add-host $HOST:$(getent hosts "$HOST" | awk '{print $1}')"
  else
    echo "--network host"
  fi
}

event() {
  echo "$(date -u +%s) $1" >> "$OUT_DIR/events.txt"
  echo "[$(date -u +%H:%M:%S)] $1"
}

ensure_router() {
  if STACK="$STACK" sh "$CI_DIR/router.sh" "$ENV_NAME" show > "$WORK_DIR/routes" 2>&1; then
    echo "Traefik runs in $STACK"
  else
    echo "Traefik does not run in $STACK: deploy the stack with the running images first"
    DEPLOY_SERVICE=none sh "$CI_DIR/deploy.sh" "$ENV_NAME" "$COMMIT" "$OUT_DIR"
  fi
}

live_service() {
  STACK="$STACK" sh "$CI_DIR/router.sh" "$ENV_NAME" show | sed -n 's/^# live: //p' > "$WORK_DIR/live"
  if [ -s "$WORK_DIR/live" ]; then
    cat "$WORK_DIR/live"
  else
    echo lms-books
  fi
}

idle_colour() {
  case "$1" in
    lms-books-blue)
      echo green
      ;;
    *)
      echo blue
      ;;
  esac
}

write_routes() {
  cat > "$WORK_DIR/routes.yml" <<YAML
# live: $1
# test: $2
http:
  middlewares:
    books-live:
      headers:
        customRequestHeaders:
          X-LMS-Route: live
    books-test:
      headers:
        customRequestHeaders:
          X-LMS-Route: test
  routers:
    books:
      entryPoints: [books]
      rule: PathPrefix(\`/\`)
      middlewares: [books-live]
      service: $1@swarm
    books-test:
      entryPoints: [books-test]
      rule: PathPrefix(\`/\`)
      middlewares: [books-test]
      service: $2@swarm
YAML
}

route() {
  write_routes "$1" "$2"
  cp "$WORK_DIR/routes.yml" "$OUT_DIR/routes-live-$1.yml"
  STACK="$STACK" sh "$CI_DIR/router.sh" "$ENV_NAME" apply "$WORK_DIR/routes.yml"
  STACK="$STACK" sh "$CI_DIR/router.sh" "$ENV_NAME" wait books "$1@swarm"
  STACK="$STACK" sh "$CI_DIR/router.sh" "$ENV_NAME" wait books-test "$2@swarm"
}

login() {
  curl -sS --max-time 10 -o /dev/null -D "$WORK_DIR/login.headers" \
    -X POST -H 'Content-Type: application/json' \
    -d "{\"username\":\"$SMOKE_USER\",\"password\":\"$SMOKE_PASSWORD\"}" \
    "http://$HOST:$USERS_PORT/api/public/login"
  sed -n 's/^[Aa]uthorization: *//p' "$WORK_DIR/login.headers" | tr -d '\r' > "$WORK_DIR/token"
  test -s "$WORK_DIR/token"
}

k6_create() {
  NAME="$1"
  PORT="$2"
  shift 2
  k6_docker create --name "$NAME" $(k6_network) \
    -e BOOKS_URL="http://$HOST:$PORT" -e ISBN="$SMOKE_ISBN" -e TOKEN="$(cat "$WORK_DIR/token")" \
    "$@" "$K6_IMAGE" run -q /tmp/bluegreen-load.js > /dev/null
  k6_docker cp "$CI_DIR/bluegreen-load.js" "$NAME:/tmp/bluegreen-load.js" > /dev/null
}

validate() {
  NAME="k6-bluegreen-$1-$$"
  echo "Validate $1 through port $2: smoke test and k6 at $VALIDATION_RATE req/s for $VALIDATION_DURATION"
  if SMOKE_BOOKS_PORT="$2" sh "$CI_DIR/smoke.sh" "$ENV_NAME" lms-books --read-only > "$OUT_DIR/smoke-$1.txt" 2>&1; then
    cat "$OUT_DIR/smoke-$1.txt"
    k6_create "$NAME" "$2" -e VALIDATE=yes -e RATE="$VALIDATION_RATE" -e DURATION="$VALIDATION_DURATION"
    K6_STATUS=0
    k6_docker start -a "$NAME" > "$OUT_DIR/k6-$1.log" 2>&1 || K6_STATUS=$?
    k6_docker cp "$NAME:/tmp/summary.json" "$OUT_DIR/k6-$1.json" > /dev/null 2>&1 || true
    k6_docker rm -f "$NAME" > /dev/null
    echo "k6 $1: $(cat "$OUT_DIR/k6-$1.json" 2> /dev/null || echo 'no summary') exit $K6_STATUS"
    test "$K6_STATUS" -eq 0
  else
    cat "$OUT_DIR/smoke-$1.txt"
    return 1
  fi
}

start_traffic() {
  if [ -n "$TRAFFIC_RATE" ]; then
    k6_create "$TRAFFIC_CONTAINER" "$BOOKS_PORT" -e RATE="$TRAFFIC_RATE" -e DURATION=60m \
      -e K6_OUT="csv=/tmp/traffic.csv"
    k6_docker start "$TRAFFIC_CONTAINER" > /dev/null
    event "traffic started on the live route at $TRAFFIC_RATE req/s"
  else
    echo "BLUEGREEN_TRAFFIC_RATE is not set: no background traffic"
  fi
}

stop_traffic() {
  if [ -n "$TRAFFIC_RATE" ]; then
    event "traffic stopped"
    k6_docker kill --signal=INT "$TRAFFIC_CONTAINER" > /dev/null 2>&1 || true
    k6_docker wait "$TRAFFIC_CONTAINER" > /dev/null || true
    k6_docker cp "$TRAFFIC_CONTAINER:/tmp/traffic.csv" "$WORK_DIR/traffic.csv" > /dev/null
    k6_docker cp "$TRAFFIC_CONTAINER:/tmp/summary.json" "$OUT_DIR/traffic-summary.json" > /dev/null
    sh "$CI_DIR/bluegreen-phases.sh" "$WORK_DIR/traffic.csv" "$OUT_DIR/events.txt" | tee "$OUT_DIR/traffic-phases.txt"
    grep -E '^(metric_name|http_reqs,)' "$WORK_DIR/traffic.csv" | gzip > "$OUT_DIR/traffic-requests.csv.gz"
  else
    echo "No background traffic to report"
  fi
}

record_digests() {
  for COLOUR in blue green; do
    echo "lms-books-$COLOUR $(docker service inspect -f '{{.Spec.TaskTemplate.ContainerSpec.Image}} replicas={{.Spec.Mode.Replicated.Replicas}}' "${STACK}_lms-books-$COLOUR" 2> /dev/null)"
  done > "$OUT_DIR/colours-$1.txt"
  cat "$OUT_DIR/colours-$1.txt"
}

scale_to_zero() {
  docker service scale --detach=false "${STACK}_$1=0" > /dev/null
  event "${STACK}_$1 scaled to 0"
}

deploy_idle() {
  event "deploy $COMMIT to the idle colour lms-books-$2"
  if DEPLOY_SERVICE="lms-books-$2" sh "$CI_DIR/deploy.sh" "$ENV_NAME" "$COMMIT" "$OUT_DIR"; then
    event "lms-books-$2 runs $COMMIT"
    route "$1" "lms-books-$2"
    wait_healthy "lms-books-$2"
    validate_idle "$1" "$2"
  else
    idle_failed "$2"
  fi
}

is_up() {
  curl -fsS --max-time 5 "http://$HOST:$BOOKS_TEST_PORT/actuator/health" 2> /dev/null | grep -q '"status":"UP"'
}

wait_healthy() {
  ELAPSED=0
  while ! is_up && [ "$ELAPSED" -lt "$HEALTHY_TIMEOUT_SECONDS" ]; do
    sleep 5
    ELAPSED=$((ELAPSED + 5))
  done
  if is_up; then
    event "$1 reports UP through the test route after ${ELAPSED}s"
  else
    event "$1 does not report UP through the test route after ${ELAPSED}s"
  fi
}

validate_idle() {
  if validate "idle-$2" "$BOOKS_TEST_PORT"; then
    switch_to "$1" "lms-books-$2"
  else
    idle_failed "$2"
  fi
}

switch_to() {
  event "switch started: live=$2"
  route "$2" "$1"
  event "switched: live=$2"
  if validate "live-$2" "$BOOKS_PORT"; then
    finish_switch "$2" "$1"
  else
    switch_back "$1" "$2"
  fi
}

finish_switch() {
  event "post-switch validation passed"
  echo "$1" > "$OUT_DIR/live.txt"
  echo "Keep $2 for ${STABLE_SECONDS}s as the instant switch-back target"
  sleep "$STABLE_SECONDS"
  event "stable period of ${STABLE_SECONDS}s ended"
  stop_traffic
  scale_to_zero "$2"
  record_digests after
  echo "Blue/green deploy of $COMMIT finished: live=$1"
}

switch_back() {
  event "switch-back started: live=$1"
  route "$1" "$2"
  event "switched back: live=$1"
  echo "Post-switch validation of $2 failed: the live route was switched back to $1 ($(cat "$OUT_DIR/previous-live-image.txt"))." > "$OUT_DIR/rollback.txt"
  echo "$1" > "$OUT_DIR/live.txt"
  stop_traffic
  scale_to_zero "$2"
  record_digests after-switch-back
  return 1
}

idle_failed() {
  event "lms-books-$1 failed before the switch: the live route is unchanged"
  stop_traffic
  scale_to_zero "lms-books-$1"
  test -f "$OUT_DIR/rollback.txt" || echo "Validation of lms-books-$1 failed before the switch: the live route was not changed." > "$OUT_DIR/rollback.txt"
  return 1
}

mkdir -p "$OUT_DIR"
: > "$OUT_DIR/events.txt"
rm -f "$OUT_DIR/rollback.txt" "$OUT_DIR/live.txt"
ensure_router
LIVE="$(live_service)"
IDLE="$(idle_colour "$LIVE")"
echo "Live service: $LIVE. Idle colour: $IDLE"
docker service inspect -f '{{.Spec.TaskTemplate.ContainerSpec.Image}}' "${STACK}_$LIVE" > "$OUT_DIR/previous-live-image.txt" 2>&1 || true
case "$IDLE" in
  blue)
    BLUE_REPLICAS="$APP_REPLICAS"
    export BLUE_REPLICAS
    ;;
  *)
    GREEN_REPLICAS="$APP_REPLICAS"
    export GREEN_REPLICAS
    ;;
esac
record_digests before
login
start_traffic
deploy_idle "$LIVE" "$IDLE"
