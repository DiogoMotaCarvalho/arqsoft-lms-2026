#!/bin/sh
set -eu

CONFIG="${1:-}"
RUNS="${RUNS:-3}"
MIN_FREE_GB="${MIN_FREE_GB:-15}"
K6_IMAGE="grafana/k6:0.54.0@sha256:1f40432b1cbe7234e977f96c362c9bc550a2d2b583d014dd8669fe40d3e9e755"

HERE="$(cd "$(dirname "$0")" && pwd)"
LOAD_DIR="$(cd "$HERE/.." && pwd)"
PERF_DIR="$(cd "$LOAD_DIR/.." && pwd)"
REPO_DIR="$(cd "$PERF_DIR/.." && pwd)"
MONO_STACK_SCRIPT="$LOAD_DIR/arq-baseline/stack.sh"
ARQ_STACK_SCRIPT="$REPO_DIR/services/lms-gateway/scripts/arq-stack.sh"
ARQ_SEED_SCRIPT="$REPO_DIR/services/lms-gateway/scripts/seed.sh"
SEED_ENV="$PERF_DIR/.seed.env"
MONO_PORT="${MONO_PORT:-8090}"
ARQ_PORT="${ARQ_PORT:-8100}"
MIX="${MIX:-full}"

usage() {
  echo "Usage: [RUNS=3] [MIX=full|reads] $0 mono-x1-knee|mono-x2-knee|arq-x2-knee"
  echo "       Y=<rps> [RUNS=3] [MIX=full|reads] $0 mono-x1|mono-x2|arq-x2"
  exit 1
}

configure() {
  case "$CONFIG" in
    mono-x1|mono-x1-knee) set_target lms-mono 1 "$MONO_PORT" ;;
    mono-x2|mono-x2-knee) set_target lms-mono 2 "$MONO_PORT" ;;
    arq-x2|arq-x2-knee) set_target lms-arq 2 "$ARQ_PORT" ;;
    *) usage ;;
  esac
}

set_target() {
  STACK="$1"
  REPLICAS="$2"
  BASE_URL="http://localhost:$3"
  case "$CONFIG" in
    *-knee) PROFILE=knee ;;
    *) PROFILE=peak ;;
  esac
  case "$MIX" in
    full) CAMPAIGN="arq-compare-$CONFIG" ;;
    reads) CAMPAIGN="arq-compare-$CONFIG-reads" ;;
    *) usage ;;
  esac
  if [ "$PROFILE" = "peak" ] && [ -z "${Y:-}" ]; then
    echo "The $CONFIG configuration needs Y (the knee measured by '$0 mono-x1-knee')"
    exit 1
  else
    echo "Configuration $CONFIG: stack $STACK, $REPLICAS instance(s), profile $PROFILE, mix $MIX"
  fi
}

deployed_sha() {
  if [ "$STACK" = "lms-mono" ]; then
    git -C "$REPO_DIR" rev-parse --short "${BASELINE_REF:-p2-arqsoft-baseline}^{commit}"
  else
    git -C "$REPO_DIR" rev-parse --short HEAD
  fi
}

ensure_disk() {
  FREE_GB=$(df -Pk "$PERF_DIR" | awk 'NR == 2 { print int($4 / 1048576) }')
  if [ "$FREE_GB" -ge "$MIN_FREE_GB" ]; then
    echo "Free disk: ${FREE_GB} GB"
  else
    echo "Free disk ${FREE_GB} GB is below ${MIN_FREE_GB} GB: abort"
    exit 1
  fi
}

remove_stack() {
  docker stack rm "$1" > /dev/null 2>&1 || true
  until [ -z "$(docker ps -aq --filter "label=com.docker.stack.namespace=$1")" ]; do
    sleep 5
  done
  until [ -z "$(docker network ls -q --filter "label=com.docker.stack.namespace=$1")" ]; do
    sleep 5
  done
  until [ -z "$(docker network ls -q --filter "name=^${1}_")" ]; do
    sleep 5
  done
  sleep 10
  docker volume ls -q --filter "name=^${1}_" | xargs -r docker volume rm > /dev/null
  echo "Stack $1 and its volumes removed"
}

deploy_fresh() {
  remove_stack lms-mono
  remove_stack lms-arq
  if [ "$STACK" = "lms-mono" ]; then
    MONO_PORT="$MONO_PORT" sh "$MONO_STACK_SCRIPT" deploy "$REPLICAS"
    seed_monolith
  else
    sh "$ARQ_STACK_SCRIPT" secrets
    ARQ_PORT="$ARQ_PORT" ARQ_REPLICAS="$REPLICAS" sh "$ARQ_STACK_SCRIPT" deploy
    ARQ_PORT="$ARQ_PORT" sh "$ARQ_SEED_SCRIPT"
  fi
}

build_arq() {
  if [ -n "${SKIP_BUILD:-}" ]; then
    echo "SKIP_BUILD set: the images of $(deployed_sha) are reused"
  else
    sh "$ARQ_STACK_SCRIPT" build
  fi
}

seed_monolith() {
  if [ ! -f "$SEED_ENV" ]; then
    umask 077
    printf 'SEED_PASSWORD=%s\n' "$(openssl rand -base64 24 | tr -d '/+=')" > "$SEED_ENV"
  else
    echo "Using the seed password in $SEED_ENV"
  fi
  . "$SEED_ENV"
  docker run --rm --network host -v "$LOAD_DIR:/scripts:ro" \
    -e "BOOKS_URL=$BASE_URL" -e "USERS_URL=$BASE_URL" -e "SEED_PASSWORD=$SEED_PASSWORD" \
    "$K6_IMAGE" run --quiet /scripts/seed.js
}

record_host() {
  {
    docker ps --format "{{.Names}} {{.Image}} {{.Status}}"
    echo "stacks on lms-p2-remote:"
    docker exec lms-p2-remote docker stack ls 2> /dev/null || echo "lms-p2-remote not reachable"
  } > "$1"
}

sample_stats() {
  echo "timestamp,container,cpu_percent,mem_usage,mem_percent" > "$1"
  while true; do
    NOW="$(date -u +%Y-%m-%dT%H:%M:%SZ)"
    docker stats --no-stream --format "{{.Name}},{{.CPUPerc}},{{.MemUsage}},{{.MemPerc}}" \
      | grep -E "^(${STACK}_|k6-arq-compare)" | sed "s/^/$NOW,/" >> "$1" || true
    sleep "${STATS_INTERVAL_SECONDS:-5}"
  done
}

run_once() {
  RUN_DIR="$OUT_DIR/run-$1"
  mkdir -p "$RUN_DIR"
  ensure_disk
  deploy_fresh > "$RUN_DIR/deploy.txt" 2>&1
  docker service ls --filter "name=${STACK}_" --format "{{.Name}} {{.Replicas}} {{.Image}}" > "$RUN_DIR/instances.txt"
  record_host "$RUN_DIR/docker-ps.txt"
  sample_stats "$RUN_DIR/stats.csv" &
  SAMPLER=$!
  set -- docker run --rm --name k6-arq-compare --network host -v "$LOAD_DIR:/scripts:ro" -v "$OUT_DIR:/out" \
    -e "BASE_URL=$BASE_URL" -e "PROFILE=$PROFILE" -e "MIX=$MIX" -e "Y=${Y:-0}" -e "RUN_ID=$CONFIG-r$1-$(date +%s)" \
    -e "WARMUP_SECONDS=${WARMUP_SECONDS:-60}" -e "READERS=${READERS:-100}" \
    -e "STEPS=${STEPS:-25,50,100,150,200,250,300,400,500,600,800,1000,1200}" -e "STEP_SECONDS=${STEP_SECONDS:-60}" \
    "$K6_IMAGE" run --quiet --summary-export "/out/run-$1-summary.json" --out "json=/out/run-$1/raw.json.gz" \
    /scripts/arq-compare/compare.js
  echo "$*" > "$RUN_DIR/command.txt"
  STATUS=0
  "$@" > "$RUN_DIR/k6.log" 2>&1 || STATUS=$?
  kill "$SAMPLER"
  echo "k6 run ${RUN_DIR##*-} finished with exit code $STATUS" | tee -a "$OUT_DIR/command.txt"
}

configure
OUT_DIR="${OUT_DIR:-$PERF_DIR/results/$CAMPAIGN/$(date -u +%Y-%m-%d)-$(deployed_sha)}"
mkdir -p "$OUT_DIR"
ensure_disk
{
  echo "date: $(date -u +%Y-%m-%dT%H:%M:%SZ)"
  echo "command: RUNS=$RUNS MIX=$MIX Y=${Y:-} READERS=${READERS:-100} STEPS=${STEPS:-25,50,100,150,200,250,300,400,500,600,800,1000,1200} $0 $CONFIG"
  echo "repository commit: $(git -C "$REPO_DIR" rev-parse HEAD)"
  echo "deployed commit: $(deployed_sha)"
  echo "k6 image: $K6_IMAGE"
  echo "host: $(uname -sm), $(docker info --format '{{.NCPU}} CPUs, {{.MemTotal}} bytes')"
} > "$OUT_DIR/command.txt"
if [ "$STACK" = "lms-arq" ]; then
  build_arq > "$OUT_DIR/build.txt" 2>&1
else
  echo "The monolith image is built by the deploy of each run"
fi
RUN=1
while [ "$RUN" -le "$RUNS" ]; do
  run_once "$RUN"
  RUN=$((RUN + 1))
done
STEP_SECONDS="${STEP_SECONDS:-60}" python3 "$HERE/compare_summary.py" "$OUT_DIR" "$PROFILE" > "$OUT_DIR/summary.md"
if [ "$PROFILE" = "peak" ]; then
  sh "$PERF_DIR/summarize.sh" "$OUT_DIR" > "$OUT_DIR/summary-k6.md"
else
  echo "Knee campaign: no k6 summary table"
fi
cat "$OUT_DIR/summary.md"
echo "Results in $OUT_DIR"
