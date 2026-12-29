#!/bin/sh
set -u

COMMIT="$1"
SECRETS_FILE="$2"
OUT_DIR="$3"

DEPLOY_HOST="${DEPLOY_HOST:-localhost}"
CI_DIR="$(cd "$(dirname "$0")/../ci" && pwd)"
UNKNOWN_COMMIT=0000000000000000000000000000000000000000
UNREACHABLE_DOCKER_HOST=ssh://deploy@127.0.0.1:1
FAILURES=0

mkdir -p "$OUT_DIR"

pass() {
  echo "PASS: $1"
}

fail() {
  echo "FAIL: $1"
  FAILURES=$((FAILURES + 1))
}

services_of() {
  docker service ls --filter "label=com.docker.stack.namespace=$1" --format '{{.Name}} {{.Image}}' | sort
}

expect_failure() {
  NAME="$1"
  EXPECTED_MESSAGE="$2"
  shift 2
  if "$@" > "$OUT_DIR/$NAME.txt" 2>&1; then
    fail "$NAME: deploy exited 0"
  elif grep -q "$EXPECTED_MESSAGE" "$OUT_DIR/$NAME.txt"; then
    pass "$NAME"
  else
    fail "$NAME: message '$EXPECTED_MESSAGE' missing"
  fi
}

test_unknown_commit_fails_and_leaves_stack_unchanged() {
  BEFORE="$(services_of lms-staging)"
  expect_failure unknown-commit "Commit tag $UNKNOWN_COMMIT not found" "$CI_DIR/deploy.sh" staging "$UNKNOWN_COMMIT"
  if [ "$(services_of lms-staging)" = "$BEFORE" ]; then
    pass "unknown-commit: lms-staging unchanged"
  else
    fail "unknown-commit: lms-staging changed"
  fi
}

test_unreachable_host_fails_with_a_clear_error() {
  expect_failure unreachable-host "Cannot reach the Docker host $UNREACHABLE_DOCKER_HOST" \
    env DOCKER_HOST="$UNREACHABLE_DOCKER_HOST" "$CI_DIR/deploy.sh" staging "$COMMIT"
}

remove_environment() {
  docker stack rm "lms-$1" > /dev/null 2>&1
  while [ -n "$(docker ps -aq --filter "label=com.docker.stack.namespace=lms-$1")" ]; do
    sleep 2
  done
  docker volume ls -q --filter "label=com.docker.stack.namespace=lms-$1" | xargs -r docker volume rm > /dev/null
  docker secret ls -q --filter "name=lms-$1-" | xargs -r docker secret rm > /dev/null
}

test_missing_secret_fails_and_names_it() {
  remove_environment dev
  expect_failure missing-secret "Missing secret lms-dev-" "$CI_DIR/deploy.sh" dev "$COMMIT"
}

expect_service() {
  SERVICE="$1"
  EXPECTED_REPLICAS="$2"
  ACTUAL_REPLICAS="$(docker service ls --filter "name=$SERVICE" --format '{{.Replicas}}')"
  if [ "$ACTUAL_REPLICAS" = "$EXPECTED_REPLICAS" ]; then
    pass "$SERVICE: $ACTUAL_REPLICAS instances"
  else
    fail "$SERVICE: '$ACTUAL_REPLICAS' instances, expected $EXPECTED_REPLICAS"
  fi
  for CONTAINER in $(docker ps -q --filter "label=com.docker.swarm.service.name=$SERVICE"); do
    REVISION="$(docker inspect -f '{{index .Config.Labels "org.opencontainers.image.revision"}}' "$CONTAINER")"
    if [ "$REVISION" = "$COMMIT" ]; then
      pass "$SERVICE: container $CONTAINER runs commit $REVISION"
    else
      fail "$SERVICE: container $CONTAINER runs commit '$REVISION'"
    fi
  done
}

expect_healthy_endpoint() {
  if curl -fsS "http://$DEPLOY_HOST:$1/actuator/health" | grep -q '"status":"UP"'; then
    pass "port $1: health UP"
  else
    fail "port $1: health not UP"
  fi
}

expect_environment() {
  ENV_NAME="$1"
  REPLICAS="$2"
  BOOKS_PORT="$3"
  USERS_PORT="$4"
  expect_service "lms-$ENV_NAME"_lms-books "$REPLICAS"
  expect_service "lms-$ENV_NAME"_lms-authnusers "$REPLICAS"
  expect_healthy_endpoint "$BOOKS_PORT"
  expect_healthy_endpoint "$USERS_PORT"
}

deploy_from_nothing() {
  remove_environment "$1"
  if "$CI_DIR/stack-secrets.sh" "$1" "$SECRETS_FILE" > "$OUT_DIR/$1-secrets.txt" 2>&1 \
    && "$CI_DIR/deploy.sh" "$1" "$COMMIT" > "$OUT_DIR/$1-deploy.txt" 2>&1; then
    pass "$1: recreated from nothing"
  else
    fail "$1: recreate failed, see $OUT_DIR"
  fi
}

test_staging_is_recreated_from_nothing() {
  deploy_from_nothing staging
  expect_environment staging 2/2 9081 9082
}

test_dev_and_prod_are_recreated_from_nothing() {
  deploy_from_nothing dev
  expect_environment dev 1/1 10081 10082
  deploy_from_nothing prod
  expect_environment prod 2/2 8081 8082
}

test_removing_staging_leaves_prod_healthy() {
  remove_environment staging
  expect_environment prod 2/2 8081 8082
}

base64url() {
  openssl base64 -A | tr '+/' '-_' | tr -d '='
}

status_with_token() {
  curl -s -o /dev/null -w '%{http_code}' -H "Authorization: Bearer $2" "http://$DEPLOY_HOST:$1/api/authors?name=a"
}

test_only_the_environment_key_signs_valid_tokens() {
  TOKEN="$(curl -s -D - -o /dev/null -H 'Content-Type: application/json' \
    -d '{"username":"maria@gmail.com","password":"Mariaroberta!123"}' \
    http://$DEPLOY_HOST:8082/api/public/login | awk 'tolower($1) == "authorization:" { print $2 }' | tr -d '\r')"
  SIGNED_PART="${TOKEN%.*}"
  OLD_KEY="$(cd "$(dirname "$0")/../.." && pwd)/services/lms-authnusers/src/main/resources/rsa.private.key"
  OLD_SIGNATURE="$(printf '%s' "$SIGNED_PART" | openssl dgst -sha256 -sign "$OLD_KEY" | base64url)"
  NEW_STATUS="$(status_with_token 8081 "$TOKEN")"
  OLD_STATUS="$(status_with_token 8081 "$SIGNED_PART.$OLD_SIGNATURE")"
  if [ -n "$TOKEN" ] && [ "$NEW_STATUS" != 401 ]; then
    pass "jwt: lms-books accepts the token from lms-authnusers ($NEW_STATUS)"
  else
    fail "jwt: lms-books rejects the token from lms-authnusers ($NEW_STATUS)"
  fi
  if [ "$OLD_STATUS" = 401 ]; then
    pass "jwt: lms-books rejects the same claims signed with the committed key (401)"
  else
    fail "jwt: lms-books accepts the committed key ($OLD_STATUS)"
  fi
}

test_unknown_commit_fails_and_leaves_stack_unchanged
test_unreachable_host_fails_with_a_clear_error
test_missing_secret_fails_and_names_it
test_staging_is_recreated_from_nothing
test_dev_and_prod_are_recreated_from_nothing
test_removing_staging_leaves_prod_healthy
test_only_the_environment_key_signs_valid_tokens

echo "Failures: $FAILURES"
test "$FAILURES" -eq 0
