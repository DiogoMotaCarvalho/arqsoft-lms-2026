#!/bin/sh
set -eu

ENV_NAME="$1"
SECRETS_FILE="${2:-}"

if [ -n "$SECRETS_FILE" ]; then
  set -a
  . "$SECRETS_FILE"
  set +a
else
  echo "No secrets file given: reading the values from the environment"
fi

create() {
  NAME="lms-$ENV_NAME-$1"
  if docker secret inspect "$NAME" > /dev/null 2>&1; then
    echo "Secret $NAME exists: kept"
  else
    docker secret create --label "lms.environment=$ENV_NAME" "$NAME" - > /dev/null
    echo "Secret $NAME created"
  fi
}

printf '%s' "$BOOKS_DB_PASSWORD" | create books-db-password
printf '%s' "$USERS_DB_PASSWORD" | create users-db-password
printf '%s' "$RABBITMQ_PASSWORD" | create rabbitmq-password
printf 'default_user = lms\ndefault_pass = %s\n' "$RABBITMQ_PASSWORD" | create rabbitmq-conf
printf '%s' "$UNLEASH_DB_PASSWORD" | create unleash-db-password
printf '*:*.%s' "$UNLEASH_ADMIN_TOKEN" | create unleash-admin-token
printf 'default:production.%s' "$UNLEASH_CLIENT_TOKEN" | create unleash-client-token
create jwt-private-key < "$JWT_PRIVATE_KEY_FILE"
create jwt-public-key < "$JWT_PUBLIC_KEY_FILE"
