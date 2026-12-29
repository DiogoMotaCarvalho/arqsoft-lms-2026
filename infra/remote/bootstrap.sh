#!/bin/sh
set -eu

DEPLOY_USER="${DEPLOY_USER:-deploy}"
DEPLOY_PUBLIC_KEY="${DEPLOY_PUBLIC_KEY:?set DEPLOY_PUBLIC_KEY to the public key of the deploy user}"
DOCKER_START_SECONDS=30
APT_GET="apt-get -q -o Acquire::Retries=5"
DEPLOY_SSH_DIR="/home/$DEPLOY_USER/.ssh"
AUTHORIZED_KEYS="$DEPLOY_SSH_DIR/authorized_keys"
SSHD_DROP_IN=/etc/ssh/sshd_config.d/10-lms.conf

install_docker() {
  if command -v docker > /dev/null 2>&1; then
    echo "Docker is installed: kept"
  else
    $APT_GET update
    $APT_GET install -y ca-certificates curl
    install -m 0755 -d /etc/apt/keyrings
    curl -fsSL https://download.docker.com/linux/ubuntu/gpg -o /etc/apt/keyrings/docker.asc
    . /etc/os-release
    echo "deb [arch=$(dpkg --print-architecture) signed-by=/etc/apt/keyrings/docker.asc] https://download.docker.com/linux/ubuntu $VERSION_CODENAME stable" > /etc/apt/sources.list.d/docker.list
    $APT_GET update
    $APT_GET install -y docker-ce docker-ce-cli containerd.io
    echo "Docker installed"
  fi
}

start_docker() {
  if docker info > /dev/null 2>&1; then
    echo "Docker is running: kept"
  else
    service_ctl start docker
    wait_for_docker
  fi
}

service_ctl() {
  if [ -d /run/systemd/system ]; then
    systemctl "$1" "$2"
  else
    service "$2" "$1"
  fi
}

wait_for_docker() {
  ATTEMPT=0
  while ! docker info > /dev/null 2>&1 && [ "$ATTEMPT" -lt "$DOCKER_START_SECONDS" ]; do
    sleep 1
    ATTEMPT=$((ATTEMPT + 1))
  done
  if docker info > /dev/null 2>&1; then
    echo "Docker started"
  else
    echo "Docker did not start within ${DOCKER_START_SECONDS}s"
    return 1
  fi
}

init_swarm() {
  if [ "$(docker info --format '{{.Swarm.ControlAvailable}}')" = "true" ]; then
    echo "Node is a Swarm manager: kept"
  else
    docker swarm init --advertise-addr "${SWARM_ADVERTISE_ADDR:-$(hostname -I | cut -d ' ' -f 1)}" > /dev/null
    echo "Swarm initialized, this node is the manager"
  fi
}

create_deploy_user() {
  if id "$DEPLOY_USER" > /dev/null 2>&1; then
    echo "User $DEPLOY_USER exists: kept"
  else
    useradd --create-home --shell /bin/bash --groups docker "$DEPLOY_USER"
    passwd --lock "$DEPLOY_USER" > /dev/null
    install -d -m 700 -o "$DEPLOY_USER" -g "$DEPLOY_USER" "$DEPLOY_SSH_DIR"
    echo "User $DEPLOY_USER created in the docker group with a locked password"
  fi
  if write_if_changed "$AUTHORIZED_KEYS" "$DEPLOY_PUBLIC_KEY"; then
    chown "$DEPLOY_USER:$DEPLOY_USER" "$AUTHORIZED_KEYS"
    chmod 600 "$AUTHORIZED_KEYS"
  fi
}

write_if_changed() {
  if [ -f "$1" ] && [ "$(cat "$1")" = "$2" ]; then
    echo "$1: kept"
    return 1
  else
    printf '%s\n' "$2" > "$1"
    echo "$1: written"
  fi
}

harden_sshd() {
  if write_if_changed "$SSHD_DROP_IN" "$(printf 'PasswordAuthentication no\nKbdInteractiveAuthentication no\nPermitRootLogin no')"; then
    service_ctl reload ssh
    echo "sshd reloaded: keys only"
  else
    echo "sshd accepts keys only: kept"
  fi
}

install_docker
start_docker
init_swarm
create_deploy_user
harden_sshd
echo "Bootstrap done"
