#!/bin/sh
set -eu

install -m 600 -o admin -g admin /run/secrets/admin_public_key /home/admin/.ssh/authorized_keys

if [ -x /etc/init.d/docker ]; then
  ulimit -Sn 1024
  rm -f /var/run/docker.pid /run/docker/containerd/containerd.pid
  service docker start
else
  echo "Docker is not installed: run infra/remote/bootstrap.sh"
fi

exec /usr/sbin/sshd -D -e
