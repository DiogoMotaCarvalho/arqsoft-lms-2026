#!/bin/sh
set -eu

GATEWAY_URL="${GATEWAY_URL:-http://localhost:${ARQ_PORT:-8100}}"
ISBN="${SMOKE_ISBN:-9789723716160}"
FAILURES=0

check() {
  NAME="$1"
  EXPECTED="$2"
  shift 2
  STATUS=$(curl -s -o /dev/null -w '%{http_code}' "$@")
  if [ "$STATUS" = "$EXPECTED" ]; then
    echo "PASS $NAME -> $STATUS"
  else
    echo "FAIL $NAME -> $STATUS (expected $EXPECTED)"
    FAILURES=$((FAILURES + 1))
  fi
}

token() {
  curl -s -D - -o /dev/null -H 'Content-Type: application/json' \
    -d "{\"username\":\"$1\",\"password\":\"$2\"}" "$GATEWAY_URL/api/public/login" \
    | tr -d '\r' | sed -n 's/^[Aa]uthorization: //p'
}

json_field() {
  sed -n "s/.*\"$1\":\"\([^\"]*\)\".*/\1/p"
}

echo "Gateway: $GATEWAY_URL"
check "authnusers POST /api/public/login" 200 -H 'Content-Type: application/json' \
  -d '{"username":"maria@gmail.com","password":"Mariaroberta!123"}' "$GATEWAY_URL/api/public/login"
LIBRARIAN="Authorization: Bearer $(token maria@gmail.com 'Mariaroberta!123')"
READER="Authorization: Bearer $(token manuel@gmail.com 'Manuelino123!')"

check "books GET /api/books/{isbn}" 200 -H "$LIBRARIAN" "$GATEWAY_URL/api/books/$ISBN"
check "books GET /api/books?title=" 200 -H "$LIBRARIAN" "$GATEWAY_URL/api/books?title=Casa"
check "books GET /api/books/{isbn}/copies" 200 -H "$LIBRARIAN" "$GATEWAY_URL/api/books/$ISBN/copies"
check "authors GET /api/authors?name=" 200 -H "$LIBRARIAN" "$GATEWAY_URL/api/authors?name=Manuel"
check "authnusers POST /api/admin/users/search" 403 -H "$READER" -H 'Content-Type: application/json' \
  -d '{"page":{"number":1,"limit":5},"query":{"username":"maria"}}' "$GATEWAY_URL/api/admin/users/search"

check "readers GET /api/readers (reader)" 200 -H "$READER" "$GATEWAY_URL/api/readers"
READER_NUMBER=$(curl -s -H "$READER" "$GATEWAY_URL/api/readers" | json_field readerNumber)
check "readers GET /api/readers (librarian)" 200 -H "$LIBRARIAN" "$GATEWAY_URL/api/readers"

LENDING=$(curl -s -H "$LIBRARIAN" -H 'Content-Type: application/json' \
  -d "{\"isbn\":\"$ISBN\",\"readerNumber\":\"$READER_NUMBER\"}" "$GATEWAY_URL/api/lendings")
LENDING_NUMBER=$(echo "$LENDING" | json_field lendingNumber)
if [ -n "$LENDING_NUMBER" ]; then
  echo "PASS lendings POST /api/lendings -> $LENDING_NUMBER"
else
  echo "FAIL lendings POST /api/lendings -> $LENDING"
  FAILURES=$((FAILURES + 1))
fi
check "lendings GET /api/lendings/{year}/{seq}" 200 -H "$LIBRARIAN" "$GATEWAY_URL/api/lendings/$LENDING_NUMBER"
check "lendings GET /api/lendings/avgDuration" 200 -H "$LIBRARIAN" "$GATEWAY_URL/api/lendings/avgDuration"
check "lendings GET /api/readers/{year}/{seq}/lendings" 200 -H "$READER" \
  "$GATEWAY_URL/api/readers/$READER_NUMBER/lendings?isbn=$ISBN"
check "lendings PATCH /api/lendings/{year}/{seq} (return)" 200 -X PATCH -H "$READER" -H 'If-Match: 0' \
  -H 'Content-Type: application/json' -d '{"commentary":"smoke"}' "$GATEWAY_URL/api/lendings/$LENDING_NUMBER"

check "monolith GET /api/genres/top5" 200 -H "$LIBRARIAN" "$GATEWAY_URL/api/genres/top5"
check "process GET /api/v1/operations/{id} without token" 401 "$GATEWAY_URL/api/v1/operations/smoke"

echo "Failures: $FAILURES"
[ "$FAILURES" -eq 0 ]
