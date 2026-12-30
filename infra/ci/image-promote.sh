#!/bin/sh
set -eu

PUBLISHED_FILE="$1"
TAG="$2"

. "$(dirname "$0")/retry.sh"

PUBLISHED_REF="$(cat "$PUBLISHED_FILE")"
REPOSITORY="${PUBLISHED_REF%@*}"

retry docker buildx imagetools create --tag "$REPOSITORY:$TAG" "$PUBLISHED_REF"
echo "Moved $REPOSITORY:$TAG to $PUBLISHED_REF"
