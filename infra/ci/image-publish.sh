#!/bin/sh
set -eu

IMAGE="$1"
TAG="$2"
MOVING_TAG="$3"
OUT_FILE="$4"

LOCAL_DIGEST="$(docker image inspect -f '{{.Id}}' "$IMAGE:$TAG")"
REMOTE_DIGEST="$(docker buildx imagetools inspect "$IMAGE:$TAG" --format '{{.Manifest.Digest}}' 2> remote-lookup.err || true)"

if [ -z "$REMOTE_DIGEST" ]; then
  if grep -q "not found" remote-lookup.err; then
    echo "Commit tag $TAG is new: pushing $LOCAL_DIGEST"
    docker push "$IMAGE:$TAG"
    docker tag "$IMAGE:$TAG" "$IMAGE:$MOVING_TAG"
    docker push "$IMAGE:$MOVING_TAG"
  else
    cat remote-lookup.err
    echo "Registry lookup of $IMAGE:$TAG failed"
    exit 1
  fi
elif [ "$REMOTE_DIGEST" = "$LOCAL_DIGEST" ]; then
  echo "Commit tag $TAG already points to $REMOTE_DIGEST: push skipped"
else
  echo "Commit tag $TAG already points to $REMOTE_DIGEST. Refusing to overwrite it with $LOCAL_DIGEST."
  exit 1
fi
rm -f remote-lookup.err

PUBLISHED_DIGEST="$(docker buildx imagetools inspect "$IMAGE:$TAG" --format '{{.Manifest.Digest}}')"
echo "Published: $IMAGE@$PUBLISHED_DIGEST"
echo "$IMAGE@$PUBLISHED_DIGEST" > "$OUT_FILE"
