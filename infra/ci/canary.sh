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
CANARY=lms-books-canary
STEPS="${CANARY_STEPS:-10 50 100}"
STEP_SECONDS="${CANARY_STEP_SECONDS:-60}"
STEP_RATE="${CANARY_STEP_RATE:-10}"
MIN_REQUESTS="${CANARY_MIN_REQUESTS:-10}"
MAX_ERROR_PERCENT="${CANARY_MAX_ERROR_PERCENT:-1}"
MAX_P95_MS="${CANARY_MAX_P95_MS:-500}"
AFTER_SECONDS="${CANARY_AFTER_SECONDS:-30}"
TRAFFIC_RATE="${CANARY_TRAFFIC_RATE:-}"
HEALTHY_TIMEOUT_SECONDS="${CANARY_HEALTHY_TIMEOUT_SECONDS:-180}"
K6_IMAGE="grafana/k6:0.54.0@sha256:1f40432b1cbe7234e977f96c362c9bc550a2d2b583d014dd8669fe40d3e9e755"
TRAFFIC_CONTAINER="k6-canary-traffic-$ENV_NAME-$$"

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

router() {
  STACK="$STACK" sh "$CI_DIR/router.sh" "$ENV_NAME" "$@"
}

event() {
  echo "$(date -u +%s) $1" >> "$OUT_DIR/events.txt"
  echo "[$(date -u +%H:%M:%S)] $1"
}

ensure_router() {
  if router show > "$WORK_DIR/routes" 2>&1; then
    echo "Traefik runs in $STACK"
  else
    echo "Traefik does not run in $STACK: deploy the stack with the running images first"
    DEPLOY_SERVICE=none sh "$CI_DIR/deploy.sh" "$ENV_NAME" "$COMMIT" "$OUT_DIR"
  fi
}

stable_service() {
  router show | sed -n 's/^# live: //p' > "$WORK_DIR/live"
  if [ -s "$WORK_DIR/live" ]; then
    cat "$WORK_DIR/live"
  else
    echo lms-books
  fi
}

write_routes() {
  cat > "$WORK_DIR/routes.yml" <<YAML
# live: $STABLE
# test: $2
# canary-weight: $3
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
      service: $1
    books-test:
      entryPoints: [books-test]
      rule: PathPrefix(\`/\`)
      middlewares: [books-test]
      service: $2@swarm
YAML
}

write_weights() {
  cat >> "$WORK_DIR/routes.yml" <<YAML
  services:
    books-canary-$1:
      weighted:
        services:
          - name: $STABLE@swarm
            weight: $((100 - $1))
          - name: $CANARY@swarm
            weight: $1
YAML
}

route_stable() {
  write_routes "$STABLE@swarm" "$1" 0
  router apply "$WORK_DIR/routes.yml"
  router wait books "$STABLE@swarm"
  router wait books-test "$1@swarm"
}

route_weighted() {
  write_routes "books-canary-$1@file" "$CANARY" "$1"
  write_weights "$1"
  cp "$WORK_DIR/routes.yml" "$OUT_DIR/routes-step-$1.yml"
  router apply "$WORK_DIR/routes.yml"
  router wait books "books-canary-$1@file"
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
  shift
  k6_docker create --name "$NAME" $(k6_network) \
    -e BOOKS_URL="http://$HOST:$BOOKS_PORT" -e ISBN="$SMOKE_ISBN" -e TOKEN="$(cat "$WORK_DIR/token")" \
    "$@" "$K6_IMAGE" run -q /tmp/bluegreen-load.js > /dev/null
  k6_docker cp "$CI_DIR/bluegreen-load.js" "$NAME:/tmp/bluegreen-load.js" > /dev/null
}

start_traffic() {
  if [ -n "$TRAFFIC_RATE" ]; then
    k6_create "$TRAFFIC_CONTAINER" -e RATE="$TRAFFIC_RATE" -e DURATION=60m -e K6_OUT="csv=/tmp/traffic.csv"
    k6_docker start "$TRAFFIC_CONTAINER" > /dev/null
    event "traffic started on the live route at $TRAFFIC_RATE req/s"
  else
    echo "CANARY_TRAFFIC_RATE is not set: each step sends $STEP_RATE req/s for ${STEP_SECONDS}s"
  fi
}

stop_traffic() {
  if [ -n "$TRAFFIC_RATE" ]; then
    event "traffic stopped"
    k6_docker kill --signal=INT "$TRAFFIC_CONTAINER" > /dev/null 2>&1 || true
    k6_docker wait "$TRAFFIC_CONTAINER" > /dev/null || true
    k6_docker cp "$TRAFFIC_CONTAINER:/tmp/traffic.csv" "$WORK_DIR/traffic.csv" > /dev/null
    k6_docker cp "$TRAFFIC_CONTAINER:/tmp/summary.json" "$OUT_DIR/traffic-summary.json" > /dev/null
    sh "$CI_DIR/canary-phases.sh" "$WORK_DIR/traffic.csv" "$OUT_DIR/events.txt" | tee "$OUT_DIR/traffic-phases.txt"
    grep -E '^(metric_name|http_reqs,)' "$WORK_DIR/traffic.csv" | gzip > "$OUT_DIR/traffic-requests.csv.gz"
  else
    echo "No background traffic to report"
  fi
}

step_traffic() {
  if [ -n "$TRAFFIC_RATE" ]; then
    sleep "$STEP_SECONDS"
  else
    k6_create "k6-canary-step-$1-$$" -e RATE="$STEP_RATE" -e DURATION="${STEP_SECONDS}s"
    k6_docker start -a "k6-canary-step-$1-$$" > /dev/null 2>&1 || true
    k6_docker cp "k6-canary-step-$1-$$:/tmp/summary.json" "$OUT_DIR/k6-step-$1.json" > /dev/null 2>&1 || true
    k6_docker rm -f "k6-canary-step-$1-$$" > /dev/null
  fi
}

record_versions() {
  for SERVICE in "$STABLE" "$CANARY"; do
    echo "$SERVICE $(docker service inspect -f '{{.Spec.TaskTemplate.ContainerSpec.Image}} replicas={{.Spec.Mode.Replicated.Replicas}}' "${STACK}_$SERVICE" 2> /dev/null)"
  done > "$OUT_DIR/versions-$1.txt"
  cat "$OUT_DIR/versions-$1.txt"
}

scale_canary_to_zero() {
  docker service scale --detach=false "${STACK}_$CANARY=0" > /dev/null
  event "${STACK}_$CANARY scaled to 0"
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
    event "$CANARY reports UP through the test route after ${ELAPSED}s"
  else
    event "$CANARY does not report UP through the test route after ${ELAPSED}s"
  fi
}

deploy_canary() {
  event "deploy $COMMIT to $CANARY with $CANARY_REPLICAS instance(s)"
  if DEPLOY_SERVICE="$CANARY" sh "$CI_DIR/deploy.sh" "$ENV_NAME" "$COMMIT" "$OUT_DIR"; then
    event "$CANARY runs $COMMIT"
    route_stable "$CANARY"
    wait_healthy
    validate_canary
  else
    canary_failed "the deploy of $CANARY failed"
  fi
}

validate_canary() {
  if SMOKE_BOOKS_PORT="$BOOKS_TEST_PORT" sh "$CI_DIR/smoke.sh" "$ENV_NAME" lms-books --read-only > "$OUT_DIR/smoke-canary.txt" 2>&1; then
    cat "$OUT_DIR/smoke-canary.txt"
    event "$CANARY passed the smoke test through the test route"
    run_steps $STEPS
  else
    cat "$OUT_DIR/smoke-canary.txt"
    canary_failed "the smoke test of $CANARY through the test route failed"
  fi
}

canary_failed() {
  event "$1: the canary received no live traffic"
  echo "$1: the canary received no live traffic." > "$OUT_DIR/rollback.txt"
  echo "$STABLE" > "$OUT_DIR/live.txt"
  scale_canary_to_zero
  stop_traffic
  record_versions after-failure
  return 1
}

run_steps() {
  if [ "$#" -gt 0 ]; then
    step "$@"
  else
    promote
  fi
}

step() {
  WEIGHT="$1"
  shift
  route_weighted "$WEIGHT"
  event "phase step-$WEIGHT: weights $STABLE=$((100 - WEIGHT)) $CANARY=$WEIGHT"
  FROM="$(router log-lines)"
  step_traffic "$WEIGHT"
  router log-since "$FROM" > "$WORK_DIR/access-step-$WEIGHT.json"
  sh "$CI_DIR/canary-metrics.sh" "$WORK_DIR/access-step-$WEIGHT.json" books@file > "$OUT_DIR/step-$WEIGHT.txt"
  cat "$OUT_DIR/step-$WEIGHT.txt"
  if step_passed "$OUT_DIR/step-$WEIGHT.txt"; then
    event "step $WEIGHT% passed"
    run_steps "$@"
  else
    rollback "step $WEIGHT% failed: $CANARY $(canary_line "$OUT_DIR/step-$WEIGHT.txt")"
  fi
}

canary_line() {
  awk -v service="$CANARY@swarm" '$1 == service { print "requests=" $2, "errors=" $3, "error%=" $4, "p95_ms=" $5 }' "$1"
}

step_passed() {
  awk -v service="$CANARY@swarm" -v min="$MIN_REQUESTS" -v max_error="$MAX_ERROR_PERCENT" -v max_p95="$MAX_P95_MS" '
    $1 == service {
      found = 1
      error = $4
      sub(/%/, "", error)
      passed = $2 >= min && error + 0 <= max_error && $5 + 0 <= max_p95
    }
    END {
      exit (found && passed) ? 0 : 1
    }
  ' "$1"
}

promote() {
  CANARY_IMAGE="$(docker service inspect -f '{{.Spec.TaskTemplate.ContainerSpec.Image}}' "${STACK}_$CANARY")"
  event "phase promotion: update $STABLE to the canary image $CANARY_IMAGE"
  if update_stable "$CANARY_IMAGE"; then
    route_stable "$STABLE"
    event "promoted: $STABLE runs $COMMIT and receives 100%"
    scale_canary_to_zero
    echo "$STABLE" > "$OUT_DIR/live.txt"
    after_period
    record_versions after
    echo "Canary rollout of $COMMIT finished: $STABLE runs the canary digest"
  else
    rollback "the promotion of $COMMIT to $STABLE failed"
  fi
}

update_stable() {
  docker service update --with-registry-auth --detach=false --quiet --image "$1" "${STACK}_$STABLE" > "$WORK_DIR/update.log" 2>&1 || true
  STATE="$(docker service inspect -f '{{if .UpdateStatus}}{{.UpdateStatus.State}}{{end}}' "${STACK}_$STABLE")"
  echo "${STACK}_$STABLE update state: $STATE"
  test "$STATE" = completed
}

rollback() {
  event "phase rollback: $1"
  route_stable "$STABLE"
  event "rolled back: $CANARY receives 0%"
  echo "$1. The live route was set back to $STABLE ($(cat "$OUT_DIR/previous-stable-image.txt")) at 100%." > "$OUT_DIR/rollback.txt"
  echo "$STABLE" > "$OUT_DIR/live.txt"
  scale_canary_to_zero
  after_period
  record_versions after-rollback
  return 1
}

after_period() {
  event "phase after"
  if [ -n "$TRAFFIC_RATE" ]; then
    sleep "$AFTER_SECONDS"
  else
    echo "No background traffic: no after period"
  fi
  stop_traffic
}

mkdir -p "$OUT_DIR"
: > "$OUT_DIR/events.txt"
rm -f "$OUT_DIR/rollback.txt" "$OUT_DIR/live.txt" "$OUT_DIR"/step-*.txt "$OUT_DIR"/routes-step-*.yml
ensure_router
STABLE="$(stable_service)"
CANARY_REPLICAS="${CANARY_REPLICAS:-1}"
export CANARY_REPLICAS
echo "Stable service: $STABLE. Canary: $CANARY. Steps: $STEPS %"
docker service inspect -f '{{.Spec.TaskTemplate.ContainerSpec.Image}}' "${STACK}_$STABLE" > "$OUT_DIR/previous-stable-image.txt" 2>&1 || true
record_versions before
login
start_traffic
deploy_canary
