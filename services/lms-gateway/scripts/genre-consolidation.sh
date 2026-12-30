#!/bin/sh
set -eu

STACK="lms-arq"
REPO_DIR="$(cd "$(dirname "$0")/../../.." && pwd)"
GATEWAY_URL="${GATEWAY_URL:-http://localhost:${ARQ_PORT:-8100}}"
SOURCE="${CONSOLIDATION_SOURCE:-Romance}"
TARGET="${CONSOLIDATION_TARGET:-Thriller}"
COMPENSATED_SOURCE="${COMPENSATION_SOURCE:-Infantil}"
COMPENSATED_TARGET="${COMPENSATION_TARGET:-Fantasia}"
TIMEOUT_SECONDS="${SAGA_TIMEOUT_SECONDS:-300}"
OUT_DIR="${OUT_DIR:-$REPO_DIR/docs/arqsoft/raw/stories/41/$(date -u +%Y-%m-%d)-$(git -C "$REPO_DIR" rev-parse --short HEAD)}"

token() {
  curl -s -D - -o /dev/null -H 'Content-Type: application/json' \
    -d "{\"username\":\"$1\",\"password\":\"$2\"}" "$GATEWAY_URL/api/public/login" \
    | tr -d '\r' | sed -n 's/^[Aa]uthorization: //p'
}

log() {
  echo "$(date -u +%Y-%m-%dT%H:%M:%SZ) $*" | tee -a "$OUT_DIR/genre-consolidation.log"
}

container() {
  docker ps -q -f "name=${STACK}_$1" | head -n 1
}

sql() {
  docker exec "$(container "$1")" psql -U lms -d "$2" -At -c "$3"
}

books_of() {
  sql books-db books "SELECT count(*) FROM book b JOIN genre g ON b.genre_pk = g.pk WHERE g.genre = '$1'"
}

readers_of() {
  sql readers-db readers "SELECT count(*) FROM reader_genre_interest WHERE genre_id = '$1'"
}

genre_state() {
  sql books-db books "SELECT coalesce(merged_into, 'ACTIVE') FROM genre WHERE genre = '$1'"
}

snapshot() {
  log "$1: books($SOURCE)=$(books_of "$SOURCE") books($TARGET)=$(books_of "$TARGET") readers($SOURCE)=$(readers_of "$SOURCE") readers($TARGET)=$(readers_of "$TARGET") genre($SOURCE)=$(genre_state "$SOURCE")"
}

consolidate() {
  NAME="$1"
  curl -s -o "$OUT_DIR/$NAME.json" -D "$OUT_DIR/$NAME.headers" -w '%{http_code} %{time_total}' \
    -H "$LIBRARIAN" -H 'Content-Type: application/json' \
    -d "{\"targetGenreId\":\"$3\"}" "$GATEWAY_URL/api/v1/genres/$2/consolidation"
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

log "1. rejection"
log "same genre: $(consolidate same-genre "$SOURCE" "$SOURCE")"
log "unknown target: $(consolidate unknown-target "$SOURCE" Poesia-41)"

log "2. happy path $SOURCE -> $TARGET"
snapshot before
log "consolidation: $(consolidate happy-path "$SOURCE" "$TARGET")"
wait_for_operation happy-path COMPLETED
snapshot after

log "3. compensation $COMPENSATED_SOURCE -> $COMPENSATED_TARGET with the writes to reader_genre_interest failing"
SOURCE="$COMPENSATED_SOURCE"
TARGET="$COMPENSATED_TARGET"
snapshot before
inject_fault reader_genre_interest
log "consolidation: $(consolidate compensation "$SOURCE" "$TARGET")"
wait_for_operation compensation COMPENSATED
remove_fault reader_genre_interest
snapshot after
