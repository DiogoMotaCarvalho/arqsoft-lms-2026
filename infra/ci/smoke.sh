#!/bin/sh
set -eu

ENV_NAME="$1"
SERVICE="$2"
MODE="${3:-full}"

STACK_DIR="$(cd "$(dirname "$0")/../stack" && pwd)"
ENV_FILE="$STACK_DIR/env/$ENV_NAME.env"
SMOKE_HOST="${DEPLOY_HOST:-localhost}"
SMOKE_USER="${SMOKE_USER:-maria@gmail.com}"
SMOKE_PASSWORD="${SMOKE_PASSWORD:-Mariaroberta!123}"
SMOKE_ISBN="${SMOKE_ISBN:-9789720706386}"

WORK_DIR="$(mktemp -d)"
trap 'rm -rf "$WORK_DIR"' EXIT

if [ -f "$ENV_FILE" ]; then
  . "$ENV_FILE"
else
  echo "Unknown environment $ENV_NAME: $ENV_FILE does not exist"
  exit 1
fi

BOOKS_URL="http://$SMOKE_HOST:${SMOKE_BOOKS_PORT:-$BOOKS_PORT}"
USERS_URL="http://$SMOKE_HOST:$USERS_PORT"

pass() {
  echo "PASS: $1"
}

fail() {
  echo "FAIL: $1"
  return 1
}

check_health() {
  if curl -fsS --max-time 10 "$1/actuator/health" | grep -q '"status":"UP"'; then
    pass "$1/actuator/health is UP"
  else
    fail "$1/actuator/health is not UP"
  fi
}

login() {
  STATUS="$(curl -sS --max-time 10 -o "$WORK_DIR/login.json" -D "$WORK_DIR/login.headers" -w '%{http_code}' \
    -X POST -H 'Content-Type: application/json' \
    -d "{\"username\":\"$SMOKE_USER\",\"password\":\"$SMOKE_PASSWORD\"}" \
    "$USERS_URL/api/public/login")"
  sed -n 's/^[Aa]uthorization: *//p' "$WORK_DIR/login.headers" | tr -d '\r' > "$WORK_DIR/token"
  if [ "$STATUS" = "200" ] && [ -s "$WORK_DIR/token" ] && grep -q "\"username\":\"$SMOKE_USER\"" "$WORK_DIR/login.json"; then
    pass "POST $USERS_URL/api/public/login as $SMOKE_USER returned 200 and a token"
  else
    fail "POST $USERS_URL/api/public/login as $SMOKE_USER returned $STATUS"
  fi
}

get_book() {
  STATUS="$(curl -sS --max-time 10 -o "$WORK_DIR/book.json" -w '%{http_code}' \
    -H "Authorization: Bearer $(cat "$WORK_DIR/token")" \
    "$BOOKS_URL/api/books/$SMOKE_ISBN")"
  if [ "$STATUS" = "200" ] && grep -q "\"isbn\":\"$SMOKE_ISBN\"" "$WORK_DIR/book.json"; then
    pass "GET $BOOKS_URL/api/books/$SMOKE_ISBN returned 200 and the seeded book"
  else
    fail "GET $BOOKS_URL/api/books/$SMOKE_ISBN returned $STATUS"
  fi
}

smoke_books() {
  check_health "$BOOKS_URL"
  login
  get_book
}

smoke_authnusers() {
  check_health "$USERS_URL"
  login
}

echo "Smoke test of $SERVICE in $ENV_NAME ($MODE): only requests that change no state"
case "$SERVICE" in
  lms-books)
    smoke_books
    ;;
  lms-authnusers)
    smoke_authnusers
    ;;
  *)
    fail "Unknown service $SERVICE"
    ;;
esac
echo "Smoke test of $SERVICE in $ENV_NAME passed"
