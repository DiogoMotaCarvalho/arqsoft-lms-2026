#!/bin/sh
set -eu

ENV_NAME="$1"
ACTION="$2"

STACK="${STACK:-lms-$ENV_NAME}"
ROUTES=/dynamic/routes.yml
ACCESS_LOG=/var/log/traefik/access.json
TIMEOUT_SECONDS="${ROUTER_TIMEOUT_SECONDS:-30}"

container() {
  docker ps -q --filter "label=com.docker.swarm.service.name=${STACK}_traefik" --filter health=healthy | head -n 1
}

healthy_container() {
  ELAPSED=0
  while [ -z "$(container)" ] && [ "$ELAPSED" -lt "$TIMEOUT_SECONDS" ]; do
    sleep 1
    ELAPSED=$((ELAPSED + 1))
  done
  container
}

traefik_exec() {
  CONTAINER="$(healthy_container)"
  if [ -n "$CONTAINER" ]; then
    docker exec -i "$CONTAINER" "$@"
  else
    echo "No healthy Traefik container for ${STACK}_traefik" >&2
    return 1
  fi
}

show() {
  traefik_exec cat "$ROUTES"
}

apply() {
  traefik_exec sh -c "cat > $ROUTES.next && mv $ROUTES.next $ROUTES" < "$1"
  echo "Applied $1 to ${STACK}_traefik"
}

router_service() {
  traefik_exec wget -qO- "http://localhost:8080/api/http/routers/$1@file" 2> /dev/null \
    | grep '"status":"enabled"' \
    | sed -n 's/.*"service":"\([^"]*\)".*/\1/p'
}

wait_for() {
  ELAPSED=0
  while [ "$(router_service "$1")" != "$2" ] && [ "$ELAPSED" -lt "$TIMEOUT_SECONDS" ]; do
    sleep 1
    ELAPSED=$((ELAPSED + 1))
  done
  if [ "$(router_service "$1")" = "$2" ]; then
    echo "Router $1 serves $2 after ${ELAPSED}s"
  else
    echo "Router $1 does not serve $2 after ${TIMEOUT_SECONDS}s"
    return 1
  fi
}

log_lines() {
  traefik_exec sh -c "touch $ACCESS_LOG && wc -l < $ACCESS_LOG" | tr -d ' '
}

log_since() {
  traefik_exec tail -n "+$(($1 + 1))" "$ACCESS_LOG"
}

case "$ACTION" in
  show)
    show
    ;;
  apply)
    apply "$3"
    ;;
  wait)
    wait_for "$3" "$4"
    ;;
  log-lines)
    log_lines
    ;;
  log-since)
    log_since "$3"
    ;;
  *)
    echo "Usage: router.sh <env> show | apply <routes.yml> | wait <router> <service> | log-lines | log-since <line>"
    exit 1
    ;;
esac
