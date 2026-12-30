#!/bin/sh
set -eu

STACK="lms-arq"
REPO_DIR="$(cd "$(dirname "$0")/../../.." && pwd)"
GATEWAY_URL="${GATEWAY_URL:-http://localhost:${ARQ_PORT:-8100}}"
TIMEOUT_SECONDS="${SAGA_TIMEOUT_SECONDS:-300}"
OUT_DIR="${OUT_DIR:-$REPO_DIR/docs/arqsoft/raw/stories/43/$(date -u +%Y-%m-%d)-$(git -C "$REPO_DIR" rev-parse --short HEAD)}"

token() {
  curl -s -D - -o /dev/null -H 'Content-Type: application/json' \
    -d "{\"username\":\"$1\",\"password\":\"$2\"}" "$GATEWAY_URL/api/public/login" \
    | tr -d '\r' | sed -n 's/^[Aa]uthorization: //p'
}

log() {
  echo "$(date -u +%Y-%m-%dT%H:%M:%SZ) $*" | tee -a "$OUT_DIR/lost-copy.log"
}

container() {
  docker ps -q -f "name=${STACK}_$1" | head -n 1
}

sql() {
  docker exec "$(container "$1")" psql -U lms -d "$2" -At -F ' ' -c "$3"
}

returned_lending() {
  sql lendings-db lendings "SELECT lending_number FROM lending WHERE returned_date IS NOT NULL LIMIT 1"
}

active_reader() {
  sql lendings-db lendings "SELECT reader_number FROM reader_replica WHERE status = 'ACTIVE' \
    AND reader_number NOT IN (SELECT reader_number FROM lending WHERE returned_date IS NULL) \
    ORDER BY reader_number DESC LIMIT 1 OFFSET $1"
}

new_lending() {
  CODE=$(borrow "$1" "$2")
  log "lending for $2: $CODE $(cat "$OUT_DIR/$1.json")" >&2
  sed -n 's/.*"lendingNumber":"\([^"]*\)".*/\1/p' "$OUT_DIR/$1.json"
}

lending_field() {
  sql lendings-db lendings "SELECT $2 FROM lending WHERE lending_number = '$1'"
}

snapshot() {
  COPY=$(lending_field "$1" copy_id)
  READER=$(lending_field "$1" reader_number)
  log "$2: lending($1)=$(lending_field "$1" "coalesce(outcome, 'ACTIVE') || ' returned=' || coalesce(returned_date::text, '-')") \
copy($COPY)=$(sql books-db books "SELECT status FROM book_copy WHERE copy_id = '$COPY'") \
copy-replica=$(sql lendings-db lendings "SELECT status FROM copy_replica WHERE copy_id = '$COPY'") \
reader($READER)=$(sql readers-db readers "SELECT membership_status FROM reader_details WHERE reader_number = '$READER'") \
reader-replica=$(sql lendings-db lendings "SELECT status FROM reader_replica WHERE reader_number = '$READER'")"
}

report_loss() {
  curl -s -o "$OUT_DIR/$1.json" -D "$OUT_DIR/$1.headers" -w '%{http_code} %{time_total}' \
    -X POST -H "$LIBRARIAN" "$GATEWAY_URL/api/v1/lendings/$2/loss"
}

wait_for_operation() {
  if grep -q "\"status\":\"$2\"" "$OUT_DIR/$1.json"; then
    log "operation reached $2 within the wait"
    return 0
  fi
  LOCATION=$(tr -d '\r' < "$OUT_DIR/$1.headers" | sed -n 's/^[Ll]ocation: //p')
  START=$(date +%s)
  while ! curl -s -H "$LIBRARIAN" "$GATEWAY_URL$LOCATION" | tee "$OUT_DIR/$1-operation.json" | grep -q "\"status\":\"$2\""; do
    if [ $(($(date +%s) - START)) -ge "$TIMEOUT_SECONDS" ]; then
      log "TIMEOUT operation $LOCATION did not reach $2"
      exit 1
    fi
    sleep 2
  done
  log "operation $LOCATION reached $2 after $(($(date +%s) - START)) s of polling"
}

wait_for_blocked_replica() {
  START=$(date +%s)
  until [ "$(sql lendings-db lendings "SELECT status FROM reader_replica WHERE reader_number = '$1'")" = "BLOCKED" ]; do
    if [ $(($(date +%s) - START)) -ge "$TIMEOUT_SECONDS" ]; then
      log "TIMEOUT reader replica $1 is not BLOCKED"
      exit 1
    fi
    sleep 1
  done
  log "reader replica $1 BLOCKED after $(($(date +%s) - START)) s"
}

borrow() {
  ISBN=$(sql lendings-db lendings "SELECT isbn FROM copy_replica WHERE status = 'AVAILABLE' LIMIT 1")
  curl -s -o "$OUT_DIR/$1.json" -w '%{http_code}' -H "$LIBRARIAN" -H 'Content-Type: application/json' \
    -d "{\"isbn\":\"$ISBN\",\"readerNumber\":\"$2\"}" "$GATEWAY_URL/api/lendings"
}

inject_fault() {
  sql readers-db readers "CREATE OR REPLACE FUNCTION lms_injected_fault() RETURNS trigger LANGUAGE plpgsql AS \$\$ BEGIN RAISE EXCEPTION 'injected fault on %', TG_TABLE_NAME; END \$\$; CREATE TRIGGER lms_injected_fault BEFORE INSERT OR UPDATE OR DELETE ON $1 FOR EACH STATEMENT EXECUTE FUNCTION lms_injected_fault()" > /dev/null
  log "fault injected: every write to $1 in readers-db fails"
}

remove_fault() {
  sql readers-db readers "DROP TRIGGER IF EXISTS lms_injected_fault ON $1" > /dev/null
  log "fault removed from $1"
}

mkdir -p "$OUT_DIR"
LIBRARIAN="Authorization: Bearer $(token maria@gmail.com 'Mariaroberta!123')"

log "1. rejection: loss of a lending that is not active"
RETURNED=$(returned_lending)
snapshot "$RETURNED" before
log "loss of $RETURNED: $(report_loss rejection "$RETURNED")"
snapshot "$RETURNED" after

log "2. happy path"
HAPPY_READER=$(active_reader 0)
HAPPY=$(new_lending happy-path-lending "$HAPPY_READER")
sleep 5
snapshot "$HAPPY" before
log "loss of $HAPPY: $(report_loss happy-path "$HAPPY")"
wait_for_operation happy-path COMPLETED
wait_for_blocked_replica "$HAPPY_READER"
snapshot "$HAPPY" after
log "new lending for $HAPPY_READER: $(borrow blocked-reader-lending "$HAPPY_READER")"
curl -s -H "$LIBRARIAN" "$GATEWAY_URL/api/lendings/$HAPPY" > "$OUT_DIR/history.json"
log "history of $HAPPY: $(cat "$OUT_DIR/history.json")"

log "3. compensation with the writes to reader_details failing"
COMPENSATED=$(new_lending compensation-lending "$(active_reader 1)")
sleep 5
snapshot "$COMPENSATED" before
inject_fault reader_details
log "loss of $COMPENSATED: $(report_loss compensation "$COMPENSATED")"
wait_for_operation compensation COMPENSATED
remove_fault reader_details
snapshot "$COMPENSATED" after
