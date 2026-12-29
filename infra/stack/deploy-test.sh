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

test_unknown_commit_fails_and_leaves_stack_unchanged
test_missing_secret_fails_and_names_it

echo "Failures: $FAILURES"
test "$FAILURES" -eq 0
