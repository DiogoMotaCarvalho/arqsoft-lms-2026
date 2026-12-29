#!/bin/sh
set -eu

ACTION="${1:-}"
REPLICAS="${2:-1}"

STACK="lms-mono"
REPO_DIR="$(cd "$(dirname "$0")/../../.." && pwd)"
STACK_FILE="$REPO_DIR/infra/stack/monolith.yml"
SECRET="lms-mono-db-password"
IMAGE_REPO="lms-monolith"
PORT="${MONO_PORT:-8090}"
TIMEOUT_SECONDS="${DEPLOY_TIMEOUT_SECONDS:-300}"
BASELINE_REF="${BASELINE_REF:-p2-arqsoft-baseline}"

export MONO_PORT="$PORT"

usage() {
  echo "Usage: $0 deploy|scale <replicas>|down|digest"
  exit 1
}

commit() {
  git -C "$REPO_DIR" rev-parse --short "$BASELINE_REF^{commit}"
}

image() {
  echo "$IMAGE_REPO:$(commit)"
}

build_image() {
  git -C "$REPO_DIR" archive --format=tar "$BASELINE_REF:monolith" | docker build -q \
    --build-arg "GIT_COMMIT=$(git -C "$REPO_DIR" rev-parse "$BASELINE_REF^{commit}")" \
    --build-arg "BUILD_DATE=$(date -u +%Y-%m-%dT%H:%M:%SZ)" \
    -t "$(image)" -
}

ensure_secret() {
  if docker secret inspect "$SECRET" > /dev/null 2>&1; then
    echo "Secret $SECRET exists: kept"
  else
    head -c 24 /dev/urandom | od -An -tx1 | tr -d ' \n' | docker secret create --label "lms.environment=mono" "$SECRET" - > /dev/null
    echo "Secret $SECRET created"
  fi
}

wait_healthy() {
  WANTED="$1"
  ELAPSED=0
  RUNNING=0
  while [ "$ELAPSED" -lt "$TIMEOUT_SECONDS" ] && [ "$RUNNING" -ne "$WANTED" ]; do
    sleep 5
    ELAPSED=$((ELAPSED + 5))
    RUNNING=$(docker ps --filter "label=com.docker.swarm.service.name=${STACK}_app" --filter "health=healthy" -q | wc -l | tr -d ' ')
  done
  if [ "$RUNNING" -eq "$WANTED" ]; then
    echo "$RUNNING healthy app instance(s) after ${ELAPSED}s"
  else
    echo "Only $RUNNING of $WANTED app instance(s) healthy after ${TIMEOUT_SECONDS}s"
    exit 1
  fi
}

deploy() {
  build_image
  ensure_secret
  MONO_IMAGE="$(image)" MONO_REPLICAS=1 docker stack deploy --detach=true -c "$STACK_FILE" "$STACK"
  wait_healthy 1
  scale "$REPLICAS"
  digest
}

scale() {
  docker service scale --detach "${STACK}_app=$1"
  wait_healthy "$1"
}

digest() {
  echo "baseline_ref=$BASELINE_REF"
  echo "commit=$(git -C "$REPO_DIR" rev-parse "$BASELINE_REF^{commit}")"
  echo "image=$(image)"
  echo "image_id=$(docker image inspect --format '{{.Id}}' "$(image)")"
  echo "replicas=$(docker service inspect --format '{{.Spec.Mode.Replicated.Replicas}}' "${STACK}_app")"
}

down() {
  docker stack rm "$STACK"
}

case "$ACTION" in
  deploy) deploy ;;
  scale) scale "$REPLICAS" ;;
  digest) digest ;;
  down) down ;;
  *) usage ;;
esac
