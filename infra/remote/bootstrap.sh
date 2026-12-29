#!/bin/sh
set -eu

DEPLOY_USER="${DEPLOY_USER:-deploy}"
DEPLOY_PUBLIC_KEY="${DEPLOY_PUBLIC_KEY:?set DEPLOY_PUBLIC_KEY to the public key of the deploy user}"

install_docker() {
  if command -v docker > /dev/null 2>&1; then
    echo "Docker is installed: kept"
  else
    apt-get update -q
    apt-get install -y -q ca-certificates curl
    install -m 0755 -d /etc/apt/keyrings
    curl -fsSL https://download.docker.com/linux/ubuntu/gpg -o /etc/apt/keyrings/docker.asc
    . /etc/os-release
    echo "deb [arch=$(dpkg --print-architecture) signed-by=/etc/apt/keyrings/docker.asc] https://download.docker.com/linux/ubuntu $VERSION_CODENAME stable" > /etc/apt/sources.list.d/docker.list
    apt-get update -q
    apt-get install -y -q docker-ce docker-ce-cli containerd.io
    echo "Docker installed"
  fi
}

start_docker() {
  if [ -d /run/systemd/system ]; then
    systemctl enable --now docker
  else
    service docker status > /dev/null 2>&1 || service docker start
  fi
  wait_for_docker
}

wait_for_docker() {
  ATTEMPT=0
  while ! docker info > /dev/null 2>&1 && [ "$ATTEMPT" -lt 30 ]; do
    sleep 1
    ATTEMPT=$((ATTEMPT + 1))
  done
  docker info --format 'Docker {{.ServerVersion}} is running'
}

init_swarm() {
  if [ "$(docker info --format '{{.Swarm.ControlAvailable}}')" = "true" ]; then
    echo "Node is a Swarm manager: kept"
  else
    docker swarm init --advertise-addr "${SWARM_ADVERTISE_ADDR:-$(hostname -I | cut -d ' ' -f 1)}"
  fi
}

create_deploy_user() {
  if id "$DEPLOY_USER" > /dev/null 2>&1; then
    echo "User $DEPLOY_USER exists: kept"
  else
    useradd --create-home --shell /bin/bash "$DEPLOY_USER"
    passwd --lock "$DEPLOY_USER" > /dev/null
    echo "User $DEPLOY_USER created with a locked password"
  fi
  usermod -aG docker "$DEPLOY_USER"
  install -d -m 700 -o "$DEPLOY_USER" -g "$DEPLOY_USER" "/home/$DEPLOY_USER/.ssh"
  printf '%s\n' "$DEPLOY_PUBLIC_KEY" > "/home/$DEPLOY_USER/.ssh/authorized_keys"
  chown "$DEPLOY_USER:$DEPLOY_USER" "/home/$DEPLOY_USER/.ssh/authorized_keys"
  chmod 600 "/home/$DEPLOY_USER/.ssh/authorized_keys"
  echo "User $DEPLOY_USER is in the docker group and accepts only its key"
}

harden_sshd() {
  printf 'PasswordAuthentication no\nKbdInteractiveAuthentication no\nPermitRootLogin no\n' > /etc/ssh/sshd_config.d/10-lms.conf
  if [ -d /run/systemd/system ]; then
    systemctl reload ssh
  else
    service ssh reload
  fi
  echo "sshd accepts keys only"
}

install_docker
start_docker
init_swarm
create_deploy_user
harden_sshd
echo "Bootstrap done"
