#!/bin/sh
set -eu

PUBLISHED_FILE="$1"
ENV_FILE="$2"
OUT_DIR="$3"

PUBLISHED_REF="$(cat "$PUBLISHED_FILE")"
PUBLISHED_DIGEST="${PUBLISHED_REF#*@}"
IMAGE="${PUBLISHED_REF%@*}"

docker image ls --format '{{.Repository}}:{{.Tag}}' "$IMAGE" | grep -v ':<none>$' | xargs -r docker image rm > /dev/null
. "$(dirname "$0")/retry.sh"
retry docker pull "$PUBLISHED_REF"
PULLED_REFS="$(docker image inspect -f '{{range .RepoDigests}}{{println .}}{{end}}' "$PUBLISHED_REF")"
echo "Pushed: $PUBLISHED_DIGEST"
echo "Pulled: $PULLED_REFS"
echo "$PULLED_REFS" | grep -qx "$IMAGE@$PUBLISHED_DIGEST"

"$(dirname "$0")/image-run-check.sh" "$PUBLISHED_REF" "$ENV_FILE" "$OUT_DIR"
