#!/bin/sh
set -eu

IMAGE="$1"
TAG="$2"
MOVING_TAG="$3"
OUT_FILE="$4"

WORK_DIR="$(mktemp -d)"
trap 'rm -rf "$WORK_DIR"' EXIT

retry() {
  ATTEMPT=1
  while ! "$@"; do
    if [ "$ATTEMPT" -lt 3 ]; then
      echo "Attempt $ATTEMPT of 3 failed: $*. Retrying in 10 s."
      ATTEMPT=$((ATTEMPT + 1))
      sleep 10
    else
      echo "Failed 3 times: $*"
      return 1
    fi
  done
}

lookup() {
  if docker buildx imagetools inspect --raw "$1" > "$WORK_DIR/manifest.json" 2> "$WORK_DIR/lookup.err"; then
    echo "sha256:$(sha256sum "$WORK_DIR/manifest.json" | cut -d ' ' -f 1)" > "$WORK_DIR/digest"
  elif grep -q "not found" "$WORK_DIR/lookup.err"; then
    : > "$WORK_DIR/digest"
  else
    cat "$WORK_DIR/lookup.err"
    return 1
  fi
}

is_local_image() {
  docker image inspect -f '{{.Id}}{{range .RepoDigests}} {{.}}{{end}}' "$IMAGE:$TAG" \
    | tr ' ' '\n' \
    | grep -qx -e "$1" -e "$IMAGE@$1"
}

LOCAL_ID="$(docker image inspect -f '{{.Id}}' "$IMAGE:$TAG")"
retry lookup "$IMAGE:$TAG"
REMOTE_DIGEST="$(cat "$WORK_DIR/digest")"
if [ -z "$REMOTE_DIGEST" ]; then
  echo "Commit tag $TAG is new: pushing local image $LOCAL_ID"
  retry docker push "$IMAGE:$TAG"
  docker tag "$IMAGE:$TAG" "$IMAGE:$MOVING_TAG"
  retry docker push "$IMAGE:$MOVING_TAG"
elif is_local_image "$REMOTE_DIGEST"; then
  echo "Commit tag $TAG already points to $REMOTE_DIGEST, the same image: push skipped"
else
  echo "Commit tag $TAG already points to $REMOTE_DIGEST. Refusing to overwrite it with local image $LOCAL_ID."
  exit 1
fi

retry lookup "$IMAGE:$TAG"
PUBLISHED_DIGEST="$(cat "$WORK_DIR/digest")"
test -n "$PUBLISHED_DIGEST"
echo "Published: $IMAGE@$PUBLISHED_DIGEST"
echo "$IMAGE@$PUBLISHED_DIGEST" > "$OUT_FILE"
