#!/bin/sh
set -eu

SERVICE="$1"

echo "# docker service ps"
docker service ps --no-trunc --format '{{.ID}} {{.Name}} {{.Image}} {{.DesiredState}} {{.CurrentState}} {{.Error}}' "$SERVICE"
echo "# update status"
docker service inspect -f '{{json .UpdateStatus}}' "$SERVICE"
echo "# health logs of the stopped instances"
for TASK in $(docker service ps -q --filter desired-state=shutdown "$SERVICE"); do
  CONTAINER="$(docker inspect -f '{{.Status.ContainerStatus.ContainerID}}' "$TASK")"
  if [ -n "$CONTAINER" ]; then
    echo "task $TASK container $CONTAINER"
    docker inspect -f '{{json .State.Health}}' "$CONTAINER" 2> /dev/null || echo "container removed"
  else
    echo "task $TASK without container"
  fi
done
