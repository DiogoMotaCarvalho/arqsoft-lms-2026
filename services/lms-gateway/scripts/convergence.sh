#!/bin/sh
set -eu

STACK="lms-arq"
REPO_DIR="$(cd "$(dirname "$0")/../../.." && pwd)"
GATEWAY_URL="${GATEWAY_URL:-http://localhost:${ARQ_PORT:-8100}}"
ISBN="${CONVERGENCE_ISBN:-9789720706386}"
REPLICAS="${ARQ_REPLICAS:-2}"
TIMEOUT_SECONDS="${CONVERGENCE_TIMEOUT_SECONDS:-300}"
OUTAGE_HOLD_SECONDS="${OUTAGE_HOLD_SECONDS:-0}"
OUT_DIR="${OUT_DIR:-$REPO_DIR/docs/arqsoft/raw/39-messaging/$(date -u +%Y-%m-%d)-$(git -C "$REPO_DIR" rev-parse --short HEAD)}"

token() {
  curl -s -D - -o /dev/null -H 'Content-Type: application/json' \
    -d "{\"username\":\"$1\",\"password\":\"$2\"}" "$GATEWAY_URL/api/public/login" \
    | tr -d '\r' | sed -n 's/^[Aa]uthorization: //p'
}

json_field() {
  sed -n "s/.*\"$1\":\"\([^\"]*\)\".*/\1/p"
}

log() {
  echo "$(date -u +%Y-%m-%dT%H:%M:%SZ) $*" | tee -a "$OUT_DIR/convergence.log"
}

lent_copies() {
  curl -s -H "$LIBRARIAN" "$GATEWAY_URL/api/books/$ISBN/copies" | grep -o '"status":"LENT"' | wc -l | tr -d ' '
}

running_tasks() {
  docker service ps --filter desired-state=running --format '{{.CurrentState}}' "${STACK}_lms-books" \
    | grep -c '^Running' || true
}

wait_for_lent_count() {
  EXPECTED="$1"
  START=$(date +%s)
  while [ "$(lent_copies)" != "$EXPECTED" ]; do
    if [ $(($(date +%s) - START)) -ge "$TIMEOUT_SECONDS" ]; then
      log "TIMEOUT lent copies of $ISBN did not reach $EXPECTED"
      exit 1
    fi
    sleep 1
  done
  log "lent copies of $ISBN = $EXPECTED after $(($(date +%s) - START)) s"
}

mkdir -p "$OUT_DIR"
LIBRARIAN="Authorization: Bearer $(token maria@gmail.com 'Mariaroberta!123')"
READER="Authorization: Bearer $(token manuel@gmail.com 'Manuelino123!')"
READER_NUMBER=$(curl -s -H "$READER" "$GATEWAY_URL/api/readers" | json_field readerNumber)

curl -s -H "$LIBRARIAN" "$GATEWAY_URL/api/books/$ISBN/copies" > "$OUT_DIR/copies-before.json"
BEFORE=$(lent_copies)
log "lent copies of $ISBN before = $BEFORE"

log "scale ${STACK}_lms-books to 0"
docker service scale --detach=true "${STACK}_lms-books=0" > /dev/null
while [ "$(running_tasks)" != "0" ]; do
  sleep 1
done
log "lms-books stopped"
curl -s -o /dev/null -w '%{http_code}\n' -H "$LIBRARIAN" "$GATEWAY_URL/api/books/$ISBN/copies" \
  | sed 's/^/GET copies while lms-books is stopped -> /' | tee -a "$OUT_DIR/convergence.log"

LENDING=$(curl -s -w '\n%{http_code}' -H "$LIBRARIAN" -H 'Content-Type: application/json' \
  -d "{\"isbn\":\"$ISBN\",\"readerNumber\":\"$READER_NUMBER\"}" "$GATEWAY_URL/api/lendings")
echo "$LENDING" > "$OUT_DIR/lending-while-books-stopped.txt"
LENDING_NUMBER=$(echo "$LENDING" | json_field lendingNumber)
log "POST /api/lendings while lms-books is stopped -> $(echo "$LENDING" | tail -1) $LENDING_NUMBER"
sleep "$OUTAGE_HOLD_SECONDS"

log "scale ${STACK}_lms-books to $REPLICAS"
docker service scale --detach=true "${STACK}_lms-books=$REPLICAS" > /dev/null
wait_for_lent_count $((BEFORE + 1))
curl -s -H "$LIBRARIAN" "$GATEWAY_URL/api/books/$ISBN/copies" > "$OUT_DIR/copies-after-lending.json"

curl -s -o /dev/null -X PATCH -H "$READER" -H 'If-Match: 0' -H 'Content-Type: application/json' \
  -d '{"commentary":"convergence"}' "$GATEWAY_URL/api/lendings/$LENDING_NUMBER"
log "PATCH /api/lendings/$LENDING_NUMBER (return)"
wait_for_lent_count "$BEFORE"
curl -s -H "$LIBRARIAN" "$GATEWAY_URL/api/books/$ISBN/copies" > "$OUT_DIR/copies-after-return.json"

docker exec "$(docker ps -q -f "name=${STACK}_rabbitmq" | head -1)" \
  rabbitmqctl list_queues name messages consumers > "$OUT_DIR/queues.txt"
log "evidence in $OUT_DIR"
