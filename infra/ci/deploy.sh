#!/bin/sh
set -eu

ENV_NAME="$1"
COMMIT="$2"
OUT_DIR="${3:-target/deploy/$ENV_NAME}"

STACK="lms-$ENV_NAME"
STACK_DIR="$(cd "$(dirname "$0")/../stack" && pwd)"
ENV_FILE="$STACK_DIR/env/$ENV_NAME.env"
REGISTRY="${REGISTRY:-ghcr.io/${GHCR_NAMESPACE:-diogomotacarvalho}}"
DEPLOY_HOST="${DEPLOY_HOST:-localhost}"
TIMEOUT_SECONDS="${DEPLOY_TIMEOUT_SECONDS:-300}"
DEPLOY_SERVICE="${DEPLOY_SERVICE:-all}"
CI_DIR="$(cd "$(dirname "$0")" && pwd)"

WORK_DIR="$(mktemp -d)"
trap 'rm -rf "$WORK_DIR"' EXIT

. "$(dirname "$0")/retry.sh"

if [ -f "$ENV_FILE" ]; then
  set -a
  . "$ENV_FILE"
  set +a
  STACK_NAME="$STACK"
  export ENV_NAME STACK_NAME
  FALLBACK_TAG="${FALLBACK_TAG:-main}"
  STACK_FILES="${STACK_FILES:-lms.yml}"
  BLUE_GREEN="${BLUE_GREEN:-no}"
else
  echo "Unknown environment $ENV_NAME: $ENV_FILE does not exist"
  exit 1
fi

compose_files() {
  for FILE in $STACK_FILES; do
    printf -- '-c %s ' "$STACK_DIR/$FILE"
  done
}

stack_config() {
  docker stack config $(compose_files)
}

required_secrets() {
  stack_config | awk '/^[a-z]/ { section = $1 } section == "secrets:" && $1 == "name:" { print $2 }'
}

check_docker_host() {
  if docker version --format '{{.Server.Version}}' > "$WORK_DIR/docker-host" 2>&1; then
    echo "Docker host ${DOCKER_HOST:-local} is reachable"
  else
    echo "Cannot reach the Docker host ${DOCKER_HOST:-local}"
    cat "$WORK_DIR/docker-host"
    return 1
  fi
}

check_secrets() {
  MISSING=0
  for SECRET in $(required_secrets); do
    if docker secret inspect "$SECRET" > /dev/null 2>&1; then
      echo "Secret $SECRET exists"
    else
      echo "Missing secret $SECRET"
      MISSING=1
    fi
  done
  test "$MISSING" -eq 0
}

resolve() {
  TAG="${2:-$COMMIT}"
  if retry lookup "$REGISTRY/$1:$TAG" >&2 && [ -s "$WORK_DIR/digest" ]; then
    echo "$REGISTRY/$1@$(cat "$WORK_DIR/digest")"
  elif [ -f "$WORK_DIR/digest" ]; then
    echo "Commit tag $TAG not found for $REGISTRY/$1" >&2
    return 1
  else
    echo "Registry lookup failed for $REGISTRY/$1:$TAG" >&2
    return 1
  fi
}

lookup() {
  rm -f "$WORK_DIR/digest"
  if docker buildx imagetools inspect --raw "$1" > "$WORK_DIR/manifest.json" 2> "$WORK_DIR/lookup.err"; then
    echo "sha256:$(sha256sum "$WORK_DIR/manifest.json" | cut -d ' ' -f 1)" > "$WORK_DIR/digest"
  elif grep -q "not found" "$WORK_DIR/lookup.err"; then
    : > "$WORK_DIR/digest"
  else
    cat "$WORK_DIR/lookup.err"
    return 1
  fi
}

resolve_for() {
  case "$DEPLOY_SERVICE" in
    all|"$1")
      resolve "$1"
      ;;
    *)
      keep_running "$1"
      ;;
  esac
}

keep_running() {
  if docker service inspect -f '{{.Spec.TaskTemplate.ContainerSpec.Image}}' "${STACK}_$1" > "$WORK_DIR/running" 2> /dev/null; then
    echo "$1 keeps the running image $(cat "$WORK_DIR/running")" >&2
    cat "$WORK_DIR/running"
  else
    echo "$1 does not run in $STACK: using the $FALLBACK_TAG tag" >&2
    resolve "$1" "$FALLBACK_TAG"
  fi
}

colour_image() {
  case "$DEPLOY_SERVICE" in
    "lms-books-$1")
      resolve lms-books
      ;;
    *)
      running_colour_image "$1"
      ;;
  esac
}

running_colour_image() {
  if [ "$BLUE_GREEN" = yes ] && docker service inspect -f '{{.Spec.TaskTemplate.ContainerSpec.Image}}' "${STACK}_lms-books-$1" > "$WORK_DIR/running" 2> /dev/null; then
    cat "$WORK_DIR/running"
  else
    echo "$BOOKS_IMAGE"
  fi
}

replicas_of() {
  if [ "$BLUE_GREEN" = yes ] && docker service inspect -f '{{.Spec.Mode.Replicated.Replicas}}' "${STACK}_$1" > "$WORK_DIR/replicas" 2> /dev/null; then
    cat "$WORK_DIR/replicas"
  else
    echo "$2"
  fi
}

record_update_start() {
  if docker service inspect "${STACK}_$1" > /dev/null 2>&1; then
    docker service inspect -f '{{.Spec.TaskTemplate.ContainerSpec.Image}}' "${STACK}_$1" > "$WORK_DIR/$1.image"
    docker service inspect -f '{{if .UpdateStatus}}{{.UpdateStatus.StartedAt}}{{end}}' "${STACK}_$1" > "$WORK_DIR/$1.started"
    docker service inspect -f '{{.Spec.Mode.Replicated.Replicas}}' "${STACK}_$1" > "$WORK_DIR/$1.replicas"
  else
    : > "$WORK_DIR/$1.image"
  fi
}

wait_for_rollout() {
  if [ -s "$WORK_DIR/$1.image" ] && [ "$(cat "$WORK_DIR/$1.image")" != "$2" ] && [ "$3" -gt 0 ] && [ "$(cat "$WORK_DIR/$1.replicas")" -gt 0 ]; then
    ROLLOUT_TIMEOUT_SECONDS="$TIMEOUT_SECONDS" \
      sh "$CI_DIR/rollout-status.sh" "${STACK}_$1" "$(cat "$WORK_DIR/$1.started")" "$OUT_DIR"
  else
    echo "${STACK}_$1 has no rolling update to follow"
  fi
}

running_tasks() {
  docker service ps "${STACK}_$1" --no-trunc --filter desired-state=running --format '{{.Image}} {{.CurrentState}}'
}

is_converged() {
  READY="$(running_tasks "$1" | grep -c "^$2 Running" || true)"
  TOTAL="$(running_tasks "$1" | grep -c . || true)"
  test "$READY" -eq "$3" && test "$TOTAL" -eq "$3"
}

all_converged() {
  is_converged lms-books "$BOOKS_IMAGE" "$BOOKS_REPLICAS" \
    && is_converged lms-books-blue "$BLUE_IMAGE" "$BLUE_REPLICAS" \
    && is_converged lms-books-green "$GREEN_IMAGE" "$GREEN_REPLICAS" \
    && is_converged lms-books-canary "$CANARY_IMAGE" "$CANARY_REPLICAS" \
    && is_converged lms-authnusers "$USERS_IMAGE" "$APP_REPLICAS"
}

wait_for_instances() {
  ELAPSED=0
  while ! all_converged && [ "$ELAPSED" -lt "$TIMEOUT_SECONDS" ]; do
    sleep 5
    ELAPSED=$((ELAPSED + 5))
  done
  if all_converged; then
    echo "All instances of each application service run the resolved images after ${ELAPSED}s"
  else
    echo "Instances did not converge within ${TIMEOUT_SECONDS}s"
    docker stack ps "$STACK" --no-trunc
    return 1
  fi
}

verify_service() {
  SERVICE="${STACK}_$1"
  RUNNING_IMAGE="$(docker service inspect -f '{{.Spec.TaskTemplate.ContainerSpec.Image}}' "$SERVICE")"
  echo "$SERVICE expected: $2"
  echo "$SERVICE running:  $RUNNING_IMAGE"
  echo "$SERVICE $RUNNING_IMAGE" >> "$OUT_DIR/deployed.txt"
  if [ "$RUNNING_IMAGE" = "$2" ]; then
    echo "$SERVICE runs the resolved digest"
  else
    echo "$SERVICE does not run the resolved digest"
    return 1
  fi
}

verify_endpoint() {
  URL="http://$DEPLOY_HOST:$1/actuator/health"
  if curl -fsS --max-time 10 "$URL" | grep -q '"status":"UP"'; then
    echo "$URL is UP"
  else
    echo "$URL is not UP"
    return 1
  fi
}

check_docker_host
BOOKS_IMAGE="$(resolve_for lms-books)"
USERS_IMAGE="$(resolve_for lms-authnusers)"
BLUE_IMAGE="$(colour_image blue)"
GREEN_IMAGE="$(colour_image green)"
CANARY_IMAGE="$(colour_image canary)"
BOOKS_REPLICAS="${BOOKS_REPLICAS:-$(replicas_of lms-books "$APP_REPLICAS")}"
BLUE_REPLICAS="${BLUE_REPLICAS:-$(replicas_of lms-books-blue 0)}"
GREEN_REPLICAS="${GREEN_REPLICAS:-$(replicas_of lms-books-green 0)}"
CANARY_REPLICAS="${CANARY_REPLICAS:-$(replicas_of lms-books-canary 0)}"
export BOOKS_IMAGE USERS_IMAGE BLUE_IMAGE GREEN_IMAGE CANARY_IMAGE BOOKS_REPLICAS BLUE_REPLICAS GREEN_REPLICAS CANARY_REPLICAS
check_secrets
record_update_start lms-books
record_update_start lms-books-blue
record_update_start lms-books-green
record_update_start lms-books-canary
record_update_start lms-authnusers

mkdir -p "$OUT_DIR"
rm -f "$OUT_DIR/rollback.txt" "$OUT_DIR/rollback-tasks.txt"
docker stack deploy --with-registry-auth --detach=true $(compose_files) "$STACK"
wait_for_rollout lms-books "$BOOKS_IMAGE" "$BOOKS_REPLICAS"
wait_for_rollout lms-books-blue "$BLUE_IMAGE" "$BLUE_REPLICAS"
wait_for_rollout lms-books-green "$GREEN_IMAGE" "$GREEN_REPLICAS"
wait_for_rollout lms-books-canary "$CANARY_IMAGE" "$CANARY_REPLICAS"
wait_for_rollout lms-authnusers "$USERS_IMAGE" "$APP_REPLICAS"
wait_for_instances

: > "$OUT_DIR/deployed.txt"
verify_service lms-books "$BOOKS_IMAGE"
verify_service lms-books-blue "$BLUE_IMAGE"
verify_service lms-books-green "$GREEN_IMAGE"
verify_service lms-books-canary "$CANARY_IMAGE"
verify_service lms-authnusers "$USERS_IMAGE"
retry verify_endpoint "$BOOKS_PORT"
retry verify_endpoint "$USERS_PORT"
echo "Deployed commit $COMMIT to $STACK"
