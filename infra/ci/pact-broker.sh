#!/bin/sh
set -eu

ACTION="$1"
SERVICE="$2"
VERSION="$3"
ENVIRONMENT="$4"
OUT_DIR="$5"

PACT_CLI_IMAGE="${PACT_CLI_IMAGE:-pactfoundation/pact-cli:1.5.0.5}"
REPORT_FILE="$OUT_DIR/$ACTION.txt"

broker_get() {
  curl -fsS -u "$PACT_BROKER_USERNAME:$PACT_BROKER_PASSWORD" -H 'Accept: application/hal+json' "$PACT_BROKER_URL$1"
}

pact_broker() {
  docker run --rm --network "$PACT_CI_NETWORK" \
    -e PACT_BROKER_BASE_URL="$PACT_BROKER_URL" \
    -e PACT_BROKER_USERNAME \
    -e PACT_BROKER_PASSWORD \
    "$PACT_CLI_IMAGE" pact-broker "$@"
}

ensure_environment() {
  if broker_get /environments | grep -qE "\"name\": *\"$ENVIRONMENT\""; then
    echo "Environment $ENVIRONMENT exists in the broker."
  else
    pact_broker create-environment --name "$ENVIRONMENT"
  fi
}

can_i_deploy() {
  set --
  for PACTICIPANT in $PACTICIPANTS; do
    set -- "$@" --pacticipant "$PACTICIPANT" --version "$VERSION"
  done
  pact_broker can-i-deploy "$@" --to-environment "$ENVIRONMENT" --retry-while-unknown 6 --retry-interval 10
}

record_deployment() {
  for PACTICIPANT in $PACTICIPANTS; do
    pact_broker record-deployment --pacticipant "$PACTICIPANT" --version "$VERSION" --environment "$ENVIRONMENT"
  done
}

run_action() {
  ensure_environment
  case "$ACTION" in
    can-i-deploy)
      can_i_deploy
      ;;
    record-deployment)
      record_deployment
      ;;
    *)
      echo "Unknown action: $ACTION"
      return 2
      ;;
  esac
}

find_pacticipants() {
  grep -oE "\"name\": *\"$SERVICE-[^\"]+\"" "$OUT_DIR/pacticipants.json" | sed -E 's/.*"([^"]+)"$/\1/' | sort -u || true
}

check_service() {
  PACTICIPANTS="$(find_pacticipants)"
  if [ -n "$PACTICIPANTS" ]; then
    run_action
  else
    echo "No pacticipants named $SERVICE-* in the broker: $SERVICE has no contracts, nothing to $ACTION."
  fi
}

mkdir -p "$OUT_DIR"
STATUS=0
if broker_get /pacticipants > "$OUT_DIR/pacticipants.json"; then
  check_service > "$REPORT_FILE" 2>&1 || STATUS=$?
else
  echo "Cannot read $PACT_BROKER_URL/pacticipants: check that the Pact Broker runs on network $PACT_CI_NETWORK and the pact-broker credential." > "$REPORT_FILE"
  STATUS=1
fi
cat "$REPORT_FILE"
exit "$STATUS"
