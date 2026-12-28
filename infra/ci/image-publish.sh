#!/bin/sh
set -eu

IMAGE="$1"
TAG="$2"
MOVING_TAG="$3"
OUT_FILE="$4"

remote_digest() {
  if docker buildx imagetools inspect --raw "$1" > remote-manifest.json 2> remote-lookup.err; then
    echo "sha256:$(sha256sum remote-manifest.json | cut -d ' ' -f 1)"
  else
    return 1
  fi
}

is_local_image() {
  docker image inspect -f '{{.Id}}{{range .RepoDigests}} {{.}}{{end}}' "$IMAGE:$TAG" \
    | tr ' ' '\n' \
    | grep -qx -e "$1" -e "$IMAGE@$1"
}

push() {
  ATTEMPT=1
  while ! docker push "$1"; do
    if [ "$ATTEMPT" -lt 3 ]; then
      echo "Push of $1 failed (attempt $ATTEMPT of 3). Retrying in 10 s."
      ATTEMPT=$((ATTEMPT + 1))
      sleep 10
    else
      echo "Push of $1 failed 3 times"
      return 1
    fi
  done
}

LOCAL_ID="$(docker image inspect -f '{{.Id}}' "$IMAGE:$TAG")"
if REMOTE_DIGEST="$(remote_digest "$IMAGE:$TAG")"; then
  if is_local_image "$REMOTE_DIGEST"; then
    echo "Commit tag $TAG already points to $REMOTE_DIGEST, the same image: push skipped"
  else
    echo "Commit tag $TAG already points to $REMOTE_DIGEST. Refusing to overwrite it with local image $LOCAL_ID."
    exit 1
  fi
elif grep -q "not found" remote-lookup.err; then
  echo "Commit tag $TAG is new: pushing local image $LOCAL_ID"
  push "$IMAGE:$TAG"
  docker tag "$IMAGE:$TAG" "$IMAGE:$MOVING_TAG"
  push "$IMAGE:$MOVING_TAG"
else
  cat remote-lookup.err
  echo "Registry lookup of $IMAGE:$TAG failed"
  exit 1
fi

PUBLISHED_DIGEST="$(remote_digest "$IMAGE:$TAG")"
rm -f remote-manifest.json remote-lookup.err
echo "Published: $IMAGE@$PUBLISHED_DIGEST"
echo "$IMAGE@$PUBLISHED_DIGEST" > "$OUT_FILE"
