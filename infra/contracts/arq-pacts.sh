#!/bin/sh
# Runs the ARQSOFT contract tests (#44), publishes the pacts to the Pact broker,
# verifies every provider against the broker and stores the evidence.
#
# Usage: infra/contracts/arq-pacts.sh [output-dir]
# The pact files are streamed to the Pact CLI container, so the script also runs inside
# the Jenkins container, whose workspace is not a path of the Docker host.
# PACT_BRANCH overrides the branch (Jenkins checks out a detached HEAD).
# Needs PACT_BROKER_USERNAME and PACT_BROKER_PASSWORD in the environment, for example:
#   set -a; . infra/jenkins/.env; set +a
set -eu

ROOT="$(git rev-parse --show-toplevel)"
SHA="$(git rev-parse HEAD)"
BRANCH="${PACT_BRANCH:-$(git rev-parse --abbrev-ref HEAD)}"
OUT_DIR="${1:-$ROOT/docs/arqsoft/raw/44-contracts/$(date -u +%F)-$(git rev-parse --short HEAD)}"
HOST_BROKER_URL="${HOST_BROKER_URL:-http://localhost:9292}"
NETWORK_BROKER_URL="${NETWORK_BROKER_URL:-http://pact-broker:9292}"
PACT_CI_NETWORK="${PACT_CI_NETWORK:-lms-ci}"
PACT_CLI_IMAGE="${PACT_CLI_IMAGE:-pactfoundation/pact-cli:1.5.0.5}"
CONSUMERS="lms-gateway lms-authnusers lms-library-process lms-books lms-lendings lms-readers"
PROVIDERS="lms-books:Books lms-readers:Readers lms-lendings:Lendings lms-authnusers:AuthnUsers lms-library-process:LibraryProcess"
PACTICIPANTS="lms-gateway lms-books lms-readers lms-lendings lms-authnusers lms-library-process"

: "${PACT_BROKER_USERNAME:?set PACT_BROKER_USERNAME}"
: "${PACT_BROKER_PASSWORD:?set PACT_BROKER_PASSWORD}"

mvnw() {
  rm -rf "$ROOT/services/$1/target/surefire-reports"
  (cd "$ROOT/services/$1" && shift && sh ./mvnw -B "$@")
}

pact_broker() {
  docker run --rm --network "$PACT_CI_NETWORK" \
    -e PACT_BROKER_BASE_URL="$NETWORK_BROKER_URL" \
    -e PACT_BROKER_USERNAME \
    -e PACT_BROKER_PASSWORD \
    "$@"
}

keep_reports() {
  mkdir -p "$OUT_DIR/$2"
  cp "$ROOT/services/$1"/target/surefire-reports/pt.psoft.g1.psoftg1.contracts.*.txt "$OUT_DIR/$2/" 2>/dev/null || true
}

run_local_contract_tests() {
  STATUS=0
  for SERVICE in $CONSUMERS; do
    echo "== $SERVICE: consumer and provider contract tests against the pacts folder"
    mvnw "$SERVICE" test -Dtest='**/contracts/*ContractTest' \
      > "$OUT_DIR/local-$SERVICE.txt" 2>&1 || STATUS=1
    keep_reports "$SERVICE" "local-$SERVICE"
  done
  git -C "$ROOT" status --short -- 'services/*/src/test/resources/pacts' > "$OUT_DIR/pact-files-changed.txt"
  return "$STATUS"
}

publish_pacts() {
  for DIR in "$ROOT"/services/*/src/test/resources/pacts; do
    echo "== publish $DIR"
    tar -C "$DIR" -cf - . | pact_broker -i --entrypoint sh "$PACT_CLI_IMAGE" -c \
      'mkdir /tmp/pacts && tar -xf - -C /tmp/pacts && pact-broker publish /tmp/pacts --consumer-app-version "$0" --branch "$1"' \
      "$SHA" "$BRANCH"
  done > "$OUT_DIR/publish.txt" 2>&1
}

verify_providers() {
  STATUS=0
  for ENTRY in $PROVIDERS; do
    SERVICE="${ENTRY%%:*}"
    NAME="${ENTRY##*:}"
    echo "== $SERVICE: verification of the broker pacts, results published"
    mvnw "$SERVICE" test -Dtest="${NAME}BrokerContractVerification" \
      -Dpactbroker.url="$HOST_BROKER_URL" \
      -Dpactbroker.auth.username="$PACT_BROKER_USERNAME" \
      -Dpactbroker.auth.password="$PACT_BROKER_PASSWORD" \
      -Dpactbroker.providerBranch="$BRANCH" \
      -Dpact.provider.version="$SHA" \
      -Dpact.provider.branch="$BRANCH" \
      -Dpact.verifier.publishResults=true \
      > "$OUT_DIR/broker-$SERVICE.txt" 2>&1 || STATUS=1
    keep_reports "$SERVICE" "broker-$SERVICE"
  done
  return "$STATUS"
}

can_i_deploy() {
  set --
  for PACTICIPANT in $PACTICIPANTS; do
    set -- "$@" --pacticipant "$PACTICIPANT" --version "$SHA"
  done
  pact_broker "$PACT_CLI_IMAGE" pact-broker can-i-deploy "$@" > "$OUT_DIR/can-i-deploy.txt" 2>&1
}

mkdir -p "$OUT_DIR"
printf 'commit %s\nbranch %s\ndate %s\n' "$SHA" "$BRANCH" "$(date -u +%FT%TZ)" > "$OUT_DIR/run.txt"
LOCAL=0
run_local_contract_tests || LOCAL=$?
publish_pacts
VERIFIED=0
verify_providers || VERIFIED=$?
DEPLOYABLE=0
can_i_deploy || DEPLOYABLE=$?
printf 'local %s\nverification %s\ncan-i-deploy %s\n' "$LOCAL" "$VERIFIED" "$DEPLOYABLE" >> "$OUT_DIR/run.txt"
cat "$OUT_DIR/run.txt" "$OUT_DIR/can-i-deploy.txt"
[ "$LOCAL" -eq 0 ] && [ "$VERIFIED" -eq 0 ] && [ "$DEPLOYABLE" -eq 0 ]
