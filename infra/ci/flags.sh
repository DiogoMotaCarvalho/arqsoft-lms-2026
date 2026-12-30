#!/bin/sh
set -eu

ENV_NAME="$1"
ACTION="${2:-apply}"
FLAG="${3:-}"
USERS="${4:-}"

STACK_DIR="$(cd "$(dirname "$0")/../stack" && pwd)"
ENV_FILE="$STACK_DIR/env/$ENV_NAME.env"
SECRETS_FILE="${SECRETS_FILE:-$STACK_DIR/local.secrets.env}"
FLAGS_HOST="${DEPLOY_HOST:-localhost}"
FLAGS_LOG="${FLAGS_LOG:-target/flags/$ENV_NAME.log}"
UNLEASH_TIMEOUT_SECONDS="${UNLEASH_TIMEOUT_SECONDS:-180}"
UNLEASH_ENVIRONMENT=production
PROJECT_URL_PATH="api/admin/projects/default/features"
DECLARED_FLAGS="books.summary"
BETA_DIR="$(cd "$(dirname "$0")" && pwd)/flags"

if [ -f "$ENV_FILE" ]; then
  . "$ENV_FILE"
else
  echo "Unknown environment $ENV_NAME: $ENV_FILE does not exist"
  exit 1
fi

if [ -z "${UNLEASH_ADMIN_TOKEN:-}" ] && [ -f "$SECRETS_FILE" ]; then
  UNLEASH_ADMIN_TOKEN="$(sed -n 's/^UNLEASH_ADMIN_TOKEN=//p' "$SECRETS_FILE")"
fi

UNLEASH_URL="http://$FLAGS_HOST:$UNLEASH_PORT"
FLAG_URL="$UNLEASH_URL/$PROJECT_URL_PATH/$FLAG"
STRATEGIES_URL="$FLAG_URL/environments/$UNLEASH_ENVIRONMENT/strategies"

unleash() {
  METHOD="$1"
  URL="$2"
  BODY="${3:-}"
  if [ -n "$BODY" ]; then
    curl -fsS --max-time 10 -X "$METHOD" -H "Authorization: *:*.$UNLEASH_ADMIN_TOKEN" \
      -H 'Content-Type: application/json' -d "$BODY" "$URL"
  else
    curl -fsS --max-time 10 -X "$METHOD" -H "Authorization: *:*.$UNLEASH_ADMIN_TOKEN" "$URL"
  fi
}

record() {
  mkdir -p "$(dirname "$FLAGS_LOG")"
  LINE="$(now) $ENV_NAME $FLAG $1"
  echo "$LINE" >> "$FLAGS_LOG"
  echo "$LINE"
}

now() {
  date -u +%Y-%m-%dT%H:%M:%S.%NZ | sed -E 's/\.([0-9]{3})[0-9]*Z$/.\1Z/'
}

wait_for_unleash() {
  ELAPSED=0
  while ! curl -fsS --max-time 5 "$UNLEASH_URL/health" > /dev/null 2>&1 && [ "$ELAPSED" -lt "$UNLEASH_TIMEOUT_SECONDS" ]; do
    sleep 5
    ELAPSED=$((ELAPSED + 5))
  done
  if curl -fsS --max-time 5 "$UNLEASH_URL/health" > /dev/null 2>&1; then
    echo "Unleash of $ENV_NAME is up at $UNLEASH_URL after ${ELAPSED}s"
  else
    echo "Unleash of $ENV_NAME is not up at $UNLEASH_URL after ${UNLEASH_TIMEOUT_SECONDS}s"
    return 1
  fi
}

apply() {
  wait_for_unleash
  for NAME in $DECLARED_FLAGS; do
    if unleash GET "$UNLEASH_URL/$PROJECT_URL_PATH/$NAME" > /dev/null 2>&1; then
      echo "Flag $NAME exists in $ENV_NAME: kept"
    else
      unleash POST "$UNLEASH_URL/$PROJECT_URL_PATH" "{\"name\":\"$NAME\",\"type\":\"release\",\"impressionData\":false}" > /dev/null
      echo "Flag $NAME created in $ENV_NAME, off"
    fi
  done
}

replace_strategy() {
  for ID in $(unleash GET "$STRATEGIES_URL" | jq -r '.[].id'); do
    unleash DELETE "$STRATEGIES_URL/$ID" > /dev/null
  done
  unleash POST "$STRATEGIES_URL" "$1" > /dev/null
  unleash POST "$FLAG_URL/environments/$UNLEASH_ENVIRONMENT/on" > /dev/null
}

ab_strategy() {
  WEIGHT_B="${AB_WEIGHT_B:-500}"
  echo "{\"name\":\"default\",\"constraints\":[],\"variants\":[\
{\"name\":\"A\",\"weight\":$((1000 - WEIGHT_B)),\"weightType\":\"variable\",\"stickiness\":\"userId\"},\
{\"name\":\"B\",\"weight\":$WEIGHT_B,\"weightType\":\"variable\",\"stickiness\":\"userId\"}]}"
}

ab_state() {
  unleash GET "$STRATEGIES_URL" | jq -c '[.[] | {name, constraints, variants: [.variants[]? | {name, weight, stickiness}]}]'
}

rollout_strategy() {
  echo "{\"name\":\"flexibleRollout\",\"constraints\":[],\"parameters\":{\"rollout\":\"$1\",\"stickiness\":\"userId\",\"groupId\":\"$FLAG\"}}"
}

set_rollout() {
  ROLLOUT_ID="$(unleash GET "$STRATEGIES_URL" | jq -r '[.[] | select(.name == "flexibleRollout")] | if length == 1 then .[0].id else empty end')"
  if [ -n "$ROLLOUT_ID" ]; then
    unleash PUT "$STRATEGIES_URL/$ROLLOUT_ID" "$(rollout_strategy "$1")" > /dev/null
    unleash POST "$FLAG_URL/environments/$UNLEASH_ENVIRONMENT/on" > /dev/null
  else
    replace_strategy "$(rollout_strategy "$1")"
  fi
}

rollout_state() {
  unleash GET "$STRATEGIES_URL" | jq -c '[.[] | {name, rollout: .parameters.rollout, stickiness: .parameters.stickiness, groupId: .parameters.groupId}]'
}

internal_strategy() {
  VALUES="$(echo "$USERS" | tr ',' '\n' | jq -R '",\(.)"' | jq -s -c .)"
  echo "{\"name\":\"default\",\"constraints\":[{\"contextName\":\"userId\",\"operator\":\"STR_ENDS_WITH\",\"values\":$VALUES}]}"
}

beta_users() {
  grep -v '^[[:space:]]*$' "$BETA_DIR/$FLAG.beta" | paste -sd ',' -
}

state() {
  unleash GET "$FLAG_URL" | jq -c --arg env "$UNLEASH_ENVIRONMENT" \
    '{name, environment: $env, enabled: (.environments[] | select(.name == $env) | .enabled), strategies: [.environments[] | select(.name == $env) | .strategies[] | {name, constraints}]}'
}

case "$ACTION" in
  apply)
    apply
    ;;
  on)
    replace_strategy '{"name":"default","constraints":[]}'
    record "on for every user"
    ;;
  ab)
    replace_strategy "$(ab_strategy)"
    record "on for every user, variants $(ab_state)"
    ;;
  ab-state)
    ab_state
    ;;
  rollout)
    PERCENT="$4"
    set_rollout "$PERCENT"
    record "on for $PERCENT% of the users by userId, strategy $(rollout_state)"
    ;;
  rollout-state)
    rollout_state
    ;;
  internal)
    replace_strategy "$(internal_strategy)"
    record "on for the users $USERS"
    ;;
  beta)
    USERS="$(beta_users)"
    replace_strategy "$(internal_strategy)"
    record "on for the beta list $FLAG.beta: $USERS"
    ;;
  off)
    unleash POST "$FLAG_URL/environments/$UNLEASH_ENVIRONMENT/off" > /dev/null
    record "off"
    ;;
  state)
    state
    ;;
  *)
    echo "Usage: flags.sh <env> [apply | on <flag> | internal <flag> <user,user> | rollout <flag> <percent> | off <flag> | state <flag>]"
    exit 1
    ;;
esac
