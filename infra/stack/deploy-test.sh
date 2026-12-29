#!/bin/sh
set -u

COMMIT="$1"
SECRETS_FILE="$2"
OUT_DIR="$3"

CI_DIR="$(cd "$(dirname "$0")/../ci" && pwd)"
UNKNOWN_COMMIT=0000000000000000000000000000000000000000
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
  if "$@" > "$OUT_DIR/$NAME.log" 2>&1; then
    fail "$NAME: deploy exited 0"
  elif grep -q "$EXPECTED_MESSAGE" "$OUT_DIR/$NAME.log"; then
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
  if curl -fsS "http://localhost:$1/actuator/health" | grep -q '"status":"UP"'; then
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
  if "$CI_DIR/stack-secrets.sh" "$1" "$SECRETS_FILE" > "$OUT_DIR/$1-secrets.log" 2>&1 \
    && "$CI_DIR/deploy.sh" "$1" "$COMMIT" > "$OUT_DIR/$1-deploy.log" 2>&1; then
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

test_unknown_commit_fails_and_leaves_stack_unchanged
test_missing_secret_fails_and_names_it
test_staging_is_recreated_from_nothing
test_dev_and_prod_are_recreated_from_nothing
test_removing_staging_leaves_prod_healthy

echo "Failures: $FAILURES"
test "$FAILURES" -eq 0
