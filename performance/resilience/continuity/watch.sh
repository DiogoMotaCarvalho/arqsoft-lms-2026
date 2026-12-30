#!/bin/sh
set -eu

SERVICE="$1"
EVENTS="$2"
STOP_FILE="$3"
INTERVAL_SECONDS="${WATCH_INTERVAL_SECONDS:-1}"

CLOCK="$(dirname "$0")/clock.sh"
LAST_HEALTHY=""
LAST_RUNNING=""
LAST_STATE=""
LAST_IMAGE=""

record() {
  if [ "$2" != "$3" ]; then
    echo "$("$CLOCK") $1 $3" >> "$EVENTS"
  else
    :
  fi
}

while [ ! -f "$STOP_FILE" ]; do
  HEALTHY="$(docker ps -q --filter "label=com.docker.swarm.service.name=$SERVICE" --filter health=healthy | wc -l | tr -d ' ')"
  RUNNING="$(docker ps -q --filter "label=com.docker.swarm.service.name=$SERVICE" | wc -l | tr -d ' ')"
  STATE="$(docker service inspect -f '{{if .UpdateStatus}}{{.UpdateStatus.State}}{{else}}none{{end}}' "$SERVICE")"
  IMAGE="$(docker service inspect -f '{{.Spec.TaskTemplate.ContainerSpec.Image}}' "$SERVICE")"
  record healthy "$LAST_HEALTHY" "$HEALTHY"
  record running "$LAST_RUNNING" "$RUNNING"
  record update-state "$LAST_STATE" "$STATE"
  record image "$LAST_IMAGE" "$IMAGE"
  LAST_HEALTHY="$HEALTHY"
  LAST_RUNNING="$RUNNING"
  LAST_STATE="$STATE"
  LAST_IMAGE="$IMAGE"
  sleep "$INTERVAL_SECONDS"
done
