#!/bin/sh
set -eu

STACK="${ROLLBACK_TEST_STACK:-lms-rollback-test}"
CI_DIR="$(cd "$(dirname "$0")/../ci" && pwd)"
WORK_DIR="$(mktemp -d)"
trap 'docker stack rm "$STACK" > /dev/null 2>&1 || true; rm -rf "$WORK_DIR"' EXIT

cat > "$WORK_DIR/stack.yml" <<'YAML'
services:
  app:
    image: busybox:1.36
    command: ["sh", "-c", "echo $${RELEASE} > /tmp/release; sleep 100000"]
    environment:
      RELEASE: ${RELEASE}
      HEALTHY: ${HEALTHY}
    healthcheck:
      test: ["CMD-SHELL", "test \"$$HEALTHY\" = yes"]
      interval: 10s
      timeout: 3s
      retries: 3
      start_period: 5s
    deploy:
      replicas: 2
      update_config:
        parallelism: 1
        order: start-first
        failure_action: rollback
        monitor: 30s
      rollback_config:
        parallelism: 1
        order: start-first
YAML

deploy() {
  RELEASE="$1" HEALTHY="$2" docker stack deploy --detach=true -c "$WORK_DIR/stack.yml" "$STACK" > /dev/null
}

started_at() {
  docker service inspect -f '{{if .UpdateStatus}}{{.UpdateStatus.StartedAt}}{{end}}' "${STACK}_app"
}

release_env() {
  docker service inspect -f '{{range .Spec.TaskTemplate.ContainerSpec.Env}}{{.}} {{end}}' "${STACK}_app"
}

wait_running() {
  ELAPSED=0
  while [ "$(docker service ps "${STACK}_app" --filter desired-state=running --format '{{.CurrentState}}' | grep -c '^Running' || true)" -lt 2 ] && [ "$ELAPSED" -lt 120 ]; do
    sleep 5
    ELAPSED=$((ELAPSED + 5))
  done
}

echo "1. Deploy release v1 (healthy)"
deploy v1 yes
wait_running
echo "Spec: $(release_env)"

echo "2. Update to release v2 (healthy): expect completed"
BEFORE="$(started_at)"
deploy v2 yes
sh "$CI_DIR/rollout-status.sh" "${STACK}_app" "$BEFORE" "$WORK_DIR/good"
echo "Spec: $(release_env)"

echo "3. Update to release v3 (health check fails): expect rollback to v2"
BEFORE="$(started_at)"
deploy v3 no
STATUS=0
sh "$CI_DIR/rollout-status.sh" "${STACK}_app" "$BEFORE" "$WORK_DIR/bad" || STATUS=$?
echo "rollout-status exit code: $STATUS"
echo "Spec: $(release_env)"
test "$STATUS" -eq 3
release_env | grep -q 'RELEASE=v2'

echo "PASS: rollback test"
