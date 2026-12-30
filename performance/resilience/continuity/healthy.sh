#!/bin/sh
set -eu

SERVICE="$1"
TIMEOUT_SECONDS="${HEALTHY_TIMEOUT_SECONDS:-300}"

REPLICAS="$(docker service inspect -f '{{.Spec.Mode.Replicated.Replicas}}' "$SERVICE")"
ELAPSED=0
HEALTHY="$(docker ps -q --filter "label=com.docker.swarm.service.name=$SERVICE" --filter health=healthy | wc -l | tr -d ' ')"
while [ "$HEALTHY" -lt "$REPLICAS" ] && [ "$ELAPSED" -lt "$TIMEOUT_SECONDS" ]; do
  sleep 5
  ELAPSED=$((ELAPSED + 5))
  HEALTHY="$(docker ps -q --filter "label=com.docker.swarm.service.name=$SERVICE" --filter health=healthy | wc -l | tr -d ' ')"
done
if [ "$HEALTHY" -ge "$REPLICAS" ]; then
  echo "$SERVICE: $HEALTHY of $REPLICAS instances healthy"
else
  echo "$SERVICE: only $HEALTHY of $REPLICAS instances healthy after $TIMEOUT_SECONDS s"
  exit 1
fi
