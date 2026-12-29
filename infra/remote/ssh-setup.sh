#!/bin/sh
set -eu

HOST_ALIAS="$1"
HOST_NAME="$2"
HOST_PORT="$3"
REMOTE_USER="$4"
KEY_FILE="$5"
KNOWN_HOSTS_FILE="$6"
HOST_KEY_ALIAS="${7:-$HOST_ALIAS}"

SSH_DIR="$HOME/.ssh"
CONFIG_DIR="$SSH_DIR/config.d"
FILES_DIR="$SSH_DIR/lms"
INCLUDE_LINE="Include config.d/*"

install -d -m 700 "$SSH_DIR" "$CONFIG_DIR" "$FILES_DIR"
install -m 600 "$KEY_FILE" "$FILES_DIR/$HOST_ALIAS.key"
install -m 644 "$KNOWN_HOSTS_FILE" "$FILES_DIR/$HOST_ALIAS.known_hosts"

cat > "$CONFIG_DIR/$HOST_ALIAS" <<EOF
Host $HOST_ALIAS
  HostName $HOST_NAME
  Port $HOST_PORT
  User $REMOTE_USER
  IdentityFile $FILES_DIR/$HOST_ALIAS.key
  IdentitiesOnly yes
  HostKeyAlias $HOST_KEY_ALIAS
  UserKnownHostsFile $FILES_DIR/$HOST_ALIAS.known_hosts
  StrictHostKeyChecking yes
EOF

if [ -f "$SSH_DIR/config" ] && grep -qxF "$INCLUDE_LINE" "$SSH_DIR/config"; then
  echo "$SSH_DIR/config includes config.d: kept"
elif [ -f "$SSH_DIR/config" ]; then
  { echo "$INCLUDE_LINE"; cat "$SSH_DIR/config"; } > "$SSH_DIR/config.new"
  mv "$SSH_DIR/config.new" "$SSH_DIR/config"
  chmod 600 "$SSH_DIR/config"
  echo "$SSH_DIR/config now includes config.d"
else
  echo "$INCLUDE_LINE" > "$SSH_DIR/config"
  chmod 600 "$SSH_DIR/config"
  echo "$SSH_DIR/config created with config.d included"
fi
echo "ssh $REMOTE_USER@$HOST_ALIAS goes to $HOST_NAME:$HOST_PORT with a pinned host key"
