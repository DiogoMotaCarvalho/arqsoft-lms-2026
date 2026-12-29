#!/bin/sh
set -u

ADMIN_TARGET="$1"
DEPLOY_TARGET="$2"
DEPLOY_PUBLIC_KEY_FILE="$3"
OUT_DIR="$4"

REMOTE_DIR="$(cd "$(dirname "$0")" && pwd)"
FAILURES=0

mkdir -p "$OUT_DIR"

pass() {
  echo "PASS: $1"
}

fail() {
  echo "FAIL: $1"
  FAILURES=$((FAILURES + 1))
}

bootstrap() {
  QUOTED_KEY="$(sed "s/'/'\\\\''/g" "$DEPLOY_PUBLIC_KEY_FILE")"
  ssh "$ADMIN_TARGET" "sudo DEPLOY_PUBLIC_KEY='$QUOTED_KEY' sh -s" < "$REMOTE_DIR/bootstrap.sh"
}

test_bootstrap_prepares_the_host() {
  if bootstrap > "$OUT_DIR/bootstrap-first.txt" 2>&1; then
    pass "first bootstrap exits 0"
  else
    fail "first bootstrap failed, see $OUT_DIR/bootstrap-first.txt"
  fi
}

test_second_bootstrap_keeps_everything() {
  if bootstrap > "$OUT_DIR/bootstrap-second.txt" 2>&1; then
    pass "second bootstrap exits 0"
  else
    fail "second bootstrap failed"
  fi
  if grep -qE "written|installed$|started|initialized|created|reloaded" "$OUT_DIR/bootstrap-second.txt"; then
    fail "second bootstrap changed something"
  else
    pass "second bootstrap changed nothing"
  fi
  for KEPT in "Docker is installed: kept" "Docker is running: kept" "Node is a Swarm manager: kept" "User deploy exists: kept" "authorized_keys: kept" "sshd accepts keys only: kept"; do
    if grep -q "$KEPT" "$OUT_DIR/bootstrap-second.txt"; then
      pass "second bootstrap: $KEPT"
    else
      fail "second bootstrap: '$KEPT' missing"
    fi
  done
}

test_deploy_user_reaches_the_swarm_over_ssh() {
  if DOCKER_HOST="ssh://$DEPLOY_TARGET" docker info --format '{{.Swarm.LocalNodeState}} {{.Swarm.ControlAvailable}}' > "$OUT_DIR/deploy-docker-info.txt" 2>&1 \
    && grep -q "^active true$" "$OUT_DIR/deploy-docker-info.txt"; then
    pass "deploy user: DOCKER_HOST=ssh://$DEPLOY_TARGET is a Swarm manager"
  else
    fail "deploy user: no Swarm manager over SSH, see $OUT_DIR/deploy-docker-info.txt"
  fi
}

test_password_login_is_refused() {
  if ssh -o BatchMode=yes -o PubkeyAuthentication=no -o PreferredAuthentications=password "$DEPLOY_TARGET" true > "$OUT_DIR/password-login.txt" 2>&1; then
    fail "password login accepted"
  elif grep -q "Permission denied (publickey)" "$OUT_DIR/password-login.txt"; then
    pass "password login refused: only publickey is offered"
  else
    fail "password login: unexpected answer, see $OUT_DIR/password-login.txt"
  fi
}

test_bootstrap_prepares_the_host
test_second_bootstrap_keeps_everything
test_deploy_user_reaches_the_swarm_over_ssh
test_password_login_is_refused

echo "Failures: $FAILURES"
test "$FAILURES" -eq 0
