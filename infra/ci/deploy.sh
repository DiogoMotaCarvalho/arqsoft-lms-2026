#!/bin/sh
set -eu

ENV_NAME="$1"
COMMIT="$2"

STACK_DIR="$(cd "$(dirname "$0")/../stack" && pwd)"
ENV_FILE="$STACK_DIR/env/$ENV_NAME.env"
REGISTRY="ghcr.io/${GHCR_NAMESPACE:-diogomotacarvalho}"

if [ -f "$ENV_FILE" ]; then
  set -a
  . "$ENV_FILE"
  set +a
else
  echo "Unknown environment $ENV_NAME: $ENV_FILE does not exist"
  exit 1
fi

stack_config() {
  docker stack config -c "$STACK_DIR/lms.yml"
}

required_secrets() {
  stack_config | awk '/^[a-z]/ { section = $1 } section == "secrets:" && $1 == "name:" { print $2 }'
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
  if DIGEST="$(docker buildx imagetools inspect --format '{{.Manifest.Digest}}' "$REGISTRY/$1:$COMMIT" 2>&1)"; then
    echo "$REGISTRY/$1@$DIGEST"
  else
    echo "Commit tag $COMMIT not found for $REGISTRY/$1: $DIGEST" >&2
    return 1
  fi
}

BOOKS_IMAGE="$(resolve lms-books)"
USERS_IMAGE="$(resolve lms-authnusers)"
export BOOKS_IMAGE USERS_IMAGE
check_secrets
