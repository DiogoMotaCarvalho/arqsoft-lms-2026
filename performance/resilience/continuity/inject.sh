#!/bin/sh
set -eu

SCENARIO="$1"
SERVICE="$2"

kill_one_instance() {
  CONTAINER="$(docker ps -q --filter "label=com.docker.swarm.service.name=$SERVICE" --filter health=healthy | head -n 1)"
  if [ -n "$CONTAINER" ]; then
    echo "docker kill $CONTAINER ($(docker inspect -f '{{.Name}}' "$CONTAINER"))"
    docker kill "$CONTAINER"
  else
    echo "No healthy instance of $SERVICE to kill"
    exit 1
  fi
}

failing_release() {
  if [ -n "${ROLLBACK_IMAGE:-}" ]; then
    echo "docker service update --detach --image $ROLLBACK_IMAGE --env-add LMS_ENVIRONMENT=prod $SERVICE"
    docker service update --detach --image "$ROLLBACK_IMAGE" --env-add LMS_ENVIRONMENT=prod "$SERVICE"
  else
    echo "docker service update --detach --health-cmd 'exit 1' $SERVICE"
    docker service update --detach --health-cmd 'exit 1' "$SERVICE"
  fi
}

case "$SCENARIO" in
  update)
    echo "docker service update --detach --force $SERVICE"
    docker service update --detach --force "$SERVICE"
    ;;
  kill)
    kill_one_instance
    ;;
  rollback)
    failing_release
    ;;
  *)
    echo "Unknown scenario $SCENARIO"
    exit 2
    ;;
esac
