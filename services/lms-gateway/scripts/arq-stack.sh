#!/bin/sh
set -eu

ACTION="${1:-}"

STACK="lms-arq"
REPO_DIR="$(cd "$(dirname "$0")/../../.." && pwd)"
STACK_FILE="$REPO_DIR/infra/stack/arqsoft.yml"
SECRETS_FILE="${ARQ_SECRETS_FILE:-$REPO_DIR/infra/stack/arq.secrets.env}"
KEYS_DIR="$REPO_DIR/infra/stack/keys"
BASELINE_REF="${BASELINE_REF:-p2-arqsoft-baseline}"
TIMEOUT_SECONDS="${DEPLOY_TIMEOUT_SECONDS:-600}"
SERVICES="lms-gateway lms-library-process lms-books lms-authnusers lms-readers lms-lendings"

export ARQ_PORT="${ARQ_PORT:-8100}"
export ARQ_REPLICAS="${ARQ_REPLICAS:-2}"
export ARQ_DATA_PROFILES="${ARQ_DATA_PROFILES:-bootstrap,seed}"

usage() {
  echo "Usage: $0 secrets|build|deploy|down|digest"
  exit 1
}

sha() {
  git -C "$REPO_DIR" rev-parse --short HEAD
}

image_of() {
  echo "$1:$(sha)"
}

mono_image() {
  echo "lms-monolith:$(git -C "$REPO_DIR" rev-parse --short "$BASELINE_REF^{commit}")"
}

random_secret() {
  openssl rand -hex 24
}

secrets() {
  umask 077
  if [ ! -f "$SECRETS_FILE" ]; then
    {
      for NAME in PROCESS_DB_PASSWORD BOOKS_DB_PASSWORD USERS_DB_PASSWORD READERS_DB_PASSWORD \
        LENDINGS_DB_PASSWORD MONO_DB_PASSWORD MONGO_PASSWORD RABBITMQ_PASSWORD; do
        echo "$NAME=$(random_secret)"
      done
    } > "$SECRETS_FILE"
    echo "Secrets file $SECRETS_FILE created"
  fi
  mkdir -p "$KEYS_DIR"
  if [ ! -f "$KEYS_DIR/arq-jwt-private.pem" ]; then
    openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out "$KEYS_DIR/arq-jwt-private.pem" 2> /dev/null
    openssl pkey -in "$KEYS_DIR/arq-jwt-private.pem" -pubout -out "$KEYS_DIR/arq-jwt-public.pem"
    echo "JWT key pair created in $KEYS_DIR"
  fi
  set -a
  . "$SECRETS_FILE"
  set +a
  printf '%s' "$PROCESS_DB_PASSWORD" | create process-db-password
  printf '%s' "$BOOKS_DB_PASSWORD" | create books-db-password
  printf '%s' "$USERS_DB_PASSWORD" | create users-db-password
  printf '%s' "$READERS_DB_PASSWORD" | create readers-db-password
  printf '%s' "$LENDINGS_DB_PASSWORD" | create lendings-db-password
  printf '%s' "$MONO_DB_PASSWORD" | create mono-db-password
  printf '%s' "$MONGO_PASSWORD" | create mongo-password
  printf '%s' "$RABBITMQ_PASSWORD" | create rabbitmq-password
  printf 'default_user = lms\ndefault_pass = %s\n' "$RABBITMQ_PASSWORD" | create rabbitmq-conf
  create jwt-private-key < "$KEYS_DIR/arq-jwt-private.pem"
  create jwt-public-key < "$KEYS_DIR/arq-jwt-public.pem"
}

create() {
  NAME="lms-arq-$1"
  if docker secret inspect "$NAME" > /dev/null 2>&1; then
    cat > /dev/null
    echo "Secret $NAME exists: kept"
  else
    docker secret create --label "lms.environment=arq" "$NAME" - > /dev/null
    echo "Secret $NAME created"
  fi
}

build() {
  for SERVICE in $SERVICES; do
    (cd "$REPO_DIR/services/$SERVICE" && ./mvnw -q -B ${MAVEN_SETTINGS:+-s "$MAVEN_SETTINGS"} package -DskipTests)
    docker build -q \
      --build-arg "GIT_COMMIT=$(git -C "$REPO_DIR" rev-parse HEAD)" \
      --build-arg "BUILD_DATE=$(date -u +%Y-%m-%dT%H:%M:%SZ)" \
      -t "$(image_of "$SERVICE")" "$REPO_DIR/services/$SERVICE" > /dev/null
    echo "Built $(image_of "$SERVICE")"
  done
  if ! docker image inspect "$(mono_image)" > /dev/null 2>&1; then
    git -C "$REPO_DIR" archive --format=tar "$BASELINE_REF:monolith" | docker build -q \
      --build-arg "GIT_COMMIT=$(git -C "$REPO_DIR" rev-parse "$BASELINE_REF^{commit}")" \
      --build-arg "BUILD_DATE=$(date -u +%Y-%m-%dT%H:%M:%SZ)" \
      -t "$(mono_image)" - > /dev/null
  fi
  echo "Built $(mono_image)"
}

deploy() {
  GATEWAY_IMAGE="$(image_of lms-gateway)" \
  PROCESS_IMAGE="$(image_of lms-library-process)" \
  BOOKS_IMAGE="$(image_of lms-books)" \
  USERS_IMAGE="$(image_of lms-authnusers)" \
  READERS_IMAGE="$(image_of lms-readers)" \
  LENDINGS_IMAGE="$(image_of lms-lendings)" \
  MONO_IMAGE="$(mono_image)" \
    docker stack deploy --detach=true -c "$STACK_FILE" "$STACK"
  wait_healthy
  digest
}

wait_healthy() {
  ELAPSED=0
  until all_healthy || [ "$ELAPSED" -ge "$TIMEOUT_SECONDS" ]; do
    sleep 10
    ELAPSED=$((ELAPSED + 10))
  done
  if all_healthy; then
    echo "Every application service of $STACK is healthy after ${ELAPSED}s"
  else
    echo "Not every application service of $STACK is healthy after ${TIMEOUT_SECONDS}s"
    docker stack ps "$STACK" --no-trunc --filter desired-state=running
    exit 1
  fi
}

all_healthy() {
  for SERVICE in $SERVICES; do
    healthy_count "$SERVICE" "$(image_of "$SERVICE")" "$ARQ_REPLICAS" || return 1
  done
  healthy_count monolith "$(mono_image)" 1
}

healthy_count() {
  COUNT=$(docker ps --filter "label=com.docker.swarm.service.name=${STACK}_$1" --filter "ancestor=$2" \
    --filter "health=healthy" -q | wc -l | tr -d ' ')
  [ "$COUNT" -ge "$3" ]
}

digest() {
  echo "commit=$(git -C "$REPO_DIR" rev-parse HEAD)"
  for SERVICE in $SERVICES; do
    echo "$SERVICE image=$(image_of "$SERVICE") id=$(docker image inspect --format '{{.Id}}' "$(image_of "$SERVICE")") replicas=$(docker service inspect --format '{{.Spec.Mode.Replicated.Replicas}}' "${STACK}_$SERVICE")"
  done
  echo "monolith image=$(mono_image) id=$(docker image inspect --format '{{.Id}}' "$(mono_image)") replicas=$(docker service inspect --format '{{.Spec.Mode.Replicated.Replicas}}' "${STACK}_monolith")"
}

down() {
  docker stack rm "$STACK"
}

case "$ACTION" in
  secrets) secrets ;;
  build) build ;;
  deploy) deploy ;;
  digest) digest ;;
  down) down ;;
  *) usage ;;
esac
