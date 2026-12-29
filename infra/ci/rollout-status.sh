#!/bin/sh
set -eu

SERVICE="$1"
PREVIOUS_START="$2"
OUT_DIR="$3"
TIMEOUT_SECONDS="${ROLLOUT_TIMEOUT_SECONDS:-600}"
POLL_SECONDS="${ROLLOUT_POLL_SECONDS:-5}"

update_field() {
  docker service inspect -f "{{if .UpdateStatus}}{{.UpdateStatus.$1}}{{end}}" "$SERVICE"
}

spec_image() {
  docker service inspect -f '{{.Spec.TaskTemplate.ContainerSpec.Image}}' "$SERVICE"
}

update_state() {
  if [ "$(update_field StartedAt)" = "$PREVIOUS_START" ]; then
    echo pending
  else
    update_field State
  fi
}

is_terminal() {
  case "$1" in
    completed|paused|rollback_completed|rollback_paused)
      return 0
      ;;
    *)
      return 1
      ;;
  esac
}

report_rollback() {
  mkdir -p "$OUT_DIR"
  {
    echo "service: $SERVICE"
    echo "state: $1"
    echo "message: $(update_field Message)"
    echo "restored image: $(spec_image)"
  } | tee -a "$OUT_DIR/rollback.txt"
  docker service ps "$SERVICE" --no-trunc --format '{{.Name}} {{.Image}} {{.DesiredState}} {{.CurrentState}} {{.Error}}' | tee -a "$OUT_DIR/rollback-tasks.txt"
}

ELAPSED=0
STATE="$(update_state)"
while ! is_terminal "$STATE" && [ "$ELAPSED" -lt "$TIMEOUT_SECONDS" ]; do
  sleep "$POLL_SECONDS"
  ELAPSED=$((ELAPSED + POLL_SECONDS))
  STATE="$(update_state)"
done

echo "$SERVICE update state after ${ELAPSED}s: $STATE"
case "$STATE" in
  completed)
    echo "$SERVICE update completed: $(spec_image)"
    ;;
  rollback_completed|rollback_paused)
    echo "ROLLBACK: $SERVICE failed the update and Swarm restored the previous version"
    report_rollback "$STATE"
    exit 3
    ;;
  *)
    echo "$SERVICE update did not finish within ${TIMEOUT_SECONDS}s"
    exit 1
    ;;
esac
