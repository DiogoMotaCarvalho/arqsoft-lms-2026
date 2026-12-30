#!/bin/sh
set -eu

STACK="lms-arq"
REPO_DIR="$(cd "$(dirname "$0")/../../.." && pwd)"
GATEWAY_URL="${GATEWAY_URL:-http://localhost:${ARQ_PORT:-8100}}"
ISBN="${CLOSURE_ISBN:-9789723716160}"
PASSWORD="${CLOSURE_PASSWORD:-Closure42!pass}"
RUN_ID="$(date -u +%s)"
TIMEOUT_SECONDS="${SAGA_TIMEOUT_SECONDS:-300}"
OUT_DIR="${OUT_DIR:-$REPO_DIR/docs/arqsoft/raw/stories/42/$(date -u +%Y-%m-%d)-$(git -C "$REPO_DIR" rev-parse --short HEAD)}"

log() {
  echo "$(date -u +%Y-%m-%dT%H:%M:%SZ) $*" | tee -a "$OUT_DIR/membership-closure.log"
}

json_field() {
  sed -n "s/.*\"$1\":\"\\([^\"]*\\)\".*/\\1/p" | head -n 1
}

token() {
  curl -s -D - -o /dev/null -H 'Content-Type: application/json' \
    -d "{\"username\":\"$1\",\"password\":\"$2\"}" "$GATEWAY_URL/api/public/login" \
    | tr -d '\r' | sed -n 's/^[Aa]uthorization: //p'
}

login_status() {
  curl -s -o /dev/null -w '%{http_code}' -H 'Content-Type: application/json' \
    -d "{\"username\":\"$1\",\"password\":\"$PASSWORD\"}" "$GATEWAY_URL/api/public/login"
}

container() {
  docker ps -q -f "name=${STACK}_$1" | head -n 1
}

sql() {
  docker exec "$(container "$1")" psql -U lms -d "$2" -At -c "$3"
}

snapshot() {
  log "$1 reader $2: membership=$(sql readers-db readers "SELECT membership_status FROM reader_details WHERE reader_number = '$2'") lending_suspended=$(sql lendings-db lendings "SELECT lending_suspended FROM reader_replica WHERE reader_number = '$2'") account_enabled=$(sql users-db users "SELECT enabled FROM t_user WHERE username = '$3'")"
}

register() {
  USERNAME="closure-$1-$RUN_ID@example.org"
  READER_NUMBER=$(curl -s -F "username=$USERNAME" -F "password=$PASSWORD" -F "fullName=Closure Reader" \
    -F 'birthDate=2000-01-01' -F 'phoneNumber=912345678' -F 'gdpr=true' \
    "$GATEWAY_URL/api/readers" | json_field readerNumber)
  START=$(date +%s)
  until [ "$(login_status "$USERNAME")" = "200" ] \
    && [ -n "$(sql lendings-db lendings "SELECT reader_number FROM reader_replica WHERE reader_number = '$READER_NUMBER'")" ]; do
    if [ $(($(date +%s) - START)) -ge "$TIMEOUT_SECONDS" ]; then
      log "TIMEOUT reader $READER_NUMBER ($USERNAME) did not reach lms-authnusers and lms-lendings"
      exit 1
    fi
    sleep 1
  done
  log "registered reader $READER_NUMBER as $USERNAME"
}

lend() {
  curl -s -H "$LIBRARIAN" -H 'Content-Type: application/json' \
    -d "{\"isbn\":\"$ISBN\",\"readerNumber\":\"$1\"}" "$GATEWAY_URL/api/lendings" | json_field lendingNumber
}

lend_status() {
  curl -s -o "$OUT_DIR/$2-lending.json" -w '%{http_code}' -H "$LIBRARIAN" -H 'Content-Type: application/json' \
    -d "{\"isbn\":\"$ISBN\",\"readerNumber\":\"$1\"}" "$GATEWAY_URL/api/lendings"
}

give_back() {
  curl -s -o /dev/null -w '%{http_code}' -X PATCH -H "Authorization: Bearer $(token "$1" "$PASSWORD")" \
    -H 'If-Match: 0' -H 'Content-Type: application/json' -d '{"commentary":"closure"}' \
    "$GATEWAY_URL/api/lendings/$2"
}

close_membership() {
  curl -s -o "$OUT_DIR/$1.json" -D "$OUT_DIR/$1.headers" -w '%{http_code} %{time_total}' \
    -X POST -H "$LIBRARIAN" "$GATEWAY_URL/api/v1/readers/$2/membership-closure"
}

wait_for_operation() {
  if grep -q "\"status\":\"$2\"" "$OUT_DIR/$1.json"; then
    cp "$OUT_DIR/$1.json" "$OUT_DIR/$1-operation.json"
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

mkdir -p "$OUT_DIR"
LIBRARIAN="Authorization: Bearer $(token maria@gmail.com 'Mariaroberta!123')"

log "1. rejection: reader with an active loan"
register rejected
REJECTED_READER="$READER_NUMBER"
REJECTED_USER="$USERNAME"
REJECTED_LOAN=$(lend "$REJECTED_READER")
log "active loan $REJECTED_LOAN"
log "closure: $(close_membership rejection "$REJECTED_READER")"
wait_for_operation rejection COMPENSATED
log "active loans in the answer: $(tr -d '\n' < "$OUT_DIR/rejection-operation.json" | sed -n 's/.*"activeLoans":\(\[[^]]*\]\).*/\1/p')"
snapshot after "$REJECTED_READER" "$REJECTED_USER"
log "loan returned: $(give_back "$REJECTED_USER" "$REJECTED_LOAN")"

log "2. happy path: reader with a returned loan"
register closed
CLOSED_READER="$READER_NUMBER"
CLOSED_USER="$USERNAME"
HISTORY_LOAN=$(lend "$CLOSED_READER")
log "loan $HISTORY_LOAN returned: $(give_back "$CLOSED_USER" "$HISTORY_LOAN")"
snapshot before "$CLOSED_READER" "$CLOSED_USER"
log "closure: $(close_membership happy-path "$CLOSED_READER")"
wait_for_operation happy-path COMPLETED
snapshot after "$CLOSED_READER" "$CLOSED_USER"
log "login of the closed reader: $(login_status "$CLOSED_USER")"
log "new loan for the closed reader: $(lend_status "$CLOSED_READER" happy-path)"
log "loan history GET /api/lendings/$HISTORY_LOAN: $(curl -s -o "$OUT_DIR/happy-path-history.json" -w '%{http_code}' -H "$LIBRARIAN" "$GATEWAY_URL/api/lendings/$HISTORY_LOAN")"

log "3. compensation: DisableUser rejected for an account unknown to lms-authnusers"
register compensated
COMPENSATED_READER="$READER_NUMBER"
COMPENSATED_USER="$USERNAME"
snapshot before "$COMPENSATED_READER" "$COMPENSATED_USER"
sql users-db users "UPDATE t_user SET username = 'hidden-$COMPENSATED_USER' WHERE username = '$COMPENSATED_USER'" > /dev/null
log "account $COMPENSATED_USER hidden in users-db"
log "closure: $(close_membership compensation "$COMPENSATED_READER")"
wait_for_operation compensation COMPENSATED
sql users-db users "UPDATE t_user SET username = '$COMPENSATED_USER' WHERE username = 'hidden-$COMPENSATED_USER'" > /dev/null
log "account $COMPENSATED_USER restored in users-db"
snapshot after "$COMPENSATED_READER" "$COMPENSATED_USER"
log "login of the compensated reader: $(login_status "$COMPENSATED_USER")"
COMPENSATED_LOAN=$(lend "$COMPENSATED_READER")
log "new loan for the compensated reader: $COMPENSATED_LOAN"
log "loan returned: $(give_back "$COMPENSATED_USER" "$COMPENSATED_LOAN")"
