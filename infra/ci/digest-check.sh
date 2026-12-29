#!/bin/sh
set -eu

ENV_NAME="$1"
SERVICE="$2"
PUBLISHED_FILE="$3"

STACK_SERVICE="lms-${ENV_NAME}_$SERVICE"
PUBLISHED_REF="$(cat "$PUBLISHED_FILE")"
SPEC_IMAGE="$(docker service inspect -f '{{.Spec.TaskTemplate.ContainerSpec.Image}}' "$STACK_SERVICE")"
TASK_IMAGES="$(docker service ps "$STACK_SERVICE" --no-trunc --filter desired-state=running --format '{{.Image}}' | sort -u)"

echo "$STACK_SERVICE published: $PUBLISHED_REF"
echo "$STACK_SERVICE service:   $SPEC_IMAGE"
echo "$STACK_SERVICE tasks:     $TASK_IMAGES"
if [ "$SPEC_IMAGE" = "$PUBLISHED_REF" ] && [ "$TASK_IMAGES" = "$PUBLISHED_REF" ]; then
  echo "PASS: $STACK_SERVICE runs the published digest"
else
  echo "FAIL: $STACK_SERVICE does not run the published digest"
  exit 1
fi
