#!/bin/sh
set -eu

REPO_DIR="$(cd "$(dirname "$0")/../../.." && pwd)"
GATEWAY_URL="${GATEWAY_URL:-http://localhost:${ARQ_PORT:-8100}}"
K6_IMAGE="grafana/k6:0.54.0@sha256:1f40432b1cbe7234e977f96c362c9bc550a2d2b583d014dd8669fe40d3e9e755"
SEED_ENV="$REPO_DIR/performance/.seed.env"
BOOKS=1000
COPIES_PER_BOOK=2

ensure_seed_password() {
  if [ ! -f "$SEED_ENV" ]; then
    umask 077
    printf 'SEED_PASSWORD=%s\n' "$(openssl rand -base64 24 | tr -d '/+=')" > "$SEED_ENV"
    echo "Created the seed password in $SEED_ENV"
  fi
  . "$SEED_ENV"
}

seed_catalogue_and_accounts() {
  CONTAINER="k6-arq-seed-$$"
  docker create --name "$CONTAINER" --network host \
    -e BOOKS_URL="$GATEWAY_URL" -e USERS_URL="$GATEWAY_URL" -e SEED_PASSWORD="$SEED_PASSWORD" \
    "$K6_IMAGE" run /scripts/seed.js > /dev/null
  docker cp "$REPO_DIR/performance/load/." "$CONTAINER:/scripts" > /dev/null
  docker start -a "$CONTAINER"
  docker rm "$CONTAINER" > /dev/null
}

isbn() {
  BODY="978$((100000000 + $1))"
  SUM=0
  POSITION=0
  while [ "$POSITION" -lt 12 ]; do
    DIGIT=$(printf '%s' "$BODY" | cut -c $((POSITION + 1)))
    WEIGHT=$((POSITION % 2 == 0 ? 1 : 3))
    SUM=$((SUM + DIGIT * WEIGHT))
    POSITION=$((POSITION + 1))
  done
  echo "$BODY$(((10 - SUM % 10) % 10))"
}

seed_copies() {
  LIBRARIAN="Authorization: Bearer $(curl -s -D - -o /dev/null -H 'Content-Type: application/json' \
    -d '{"username":"maria@gmail.com","password":"Mariaroberta!123"}' "$GATEWAY_URL/api/public/login" \
    | tr -d '\r' | sed -n 's/^[Aa]uthorization: //p')"
  BOOK=1
  CREATED=0
  while [ "$BOOK" -le "$BOOKS" ]; do
    ISBN=$(isbn "$BOOK")
    EXISTING=$(curl -s -H "$LIBRARIAN" "$GATEWAY_URL/api/books/$ISBN/copies" | grep -o '"copyId"' | wc -l | tr -d ' ')
    while [ "$EXISTING" -lt "$COPIES_PER_BOOK" ]; do
      curl -s -o /dev/null -X POST -H "$LIBRARIAN" "$GATEWAY_URL/api/books/$ISBN/copies"
      EXISTING=$((EXISTING + 1))
      CREATED=$((CREATED + 1))
    done
    BOOK=$((BOOK + 1))
  done
  echo "Copies created: $CREATED"
}

ensure_seed_password
seed_catalogue_and_accounts
seed_copies
echo "lms-readers and lms-lendings are seeded by their 'seed' profile (ARQ_DATA_PROFILES=bootstrap,seed)"
