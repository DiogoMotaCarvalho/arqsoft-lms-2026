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
