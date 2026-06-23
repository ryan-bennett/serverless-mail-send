#!/usr/bin/env bash
#
# Shared mechanism for the ministack-backed environments (integration test + local dev).
#
# This library builds the Quarkus native Lambda, runs ministack via docker-compose, and
# deploys the CDK stack (infra/) into ministack with the SES endpoint pointed at the
# emulator. Both infra/integration/integration-deploy.sh and infra/integration/local-env.sh
# source this file so they share exactly the same build/deploy/wiring behaviour.
#
# Source this file; do not execute it directly.

# ---------------------------------------------------------------------------------------
# Paths (resolved relative to this library, so callers work from any directory)
# ---------------------------------------------------------------------------------------
LIB_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${LIB_DIR}/../.." && pwd)"
INFRA_DIR="${REPO_ROOT}/infra"
COMPOSE_FILE="${LIB_DIR}/docker-compose.yml"
FUNCTION_ZIP="${REPO_ROOT}/target/function.zip"
OUTPUTS_FILE="${OUTPUTS_FILE:-${INFRA_DIR}/cdk-outputs.json}"

# ---------------------------------------------------------------------------------------
# Configuration (override via environment)
# ---------------------------------------------------------------------------------------
export AWS_ENDPOINT_URL="${AWS_ENDPOINT_URL:-http://localhost:4566}"
export AWS_ACCESS_KEY_ID="${AWS_ACCESS_KEY_ID:-test}"
export AWS_SECRET_ACCESS_KEY="${AWS_SECRET_ACCESS_KEY:-test}"
export AWS_DEFAULT_REGION="${AWS_DEFAULT_REGION:-us-east-1}"
export AWS_REGION="${AWS_DEFAULT_REGION}"
export CDK_DEFAULT_ACCOUNT="000000000000"
export CDK_DEFAULT_REGION="${AWS_DEFAULT_REGION}"

STACK_NAME="ServerlessMailSendStack"
MINISTACK_CONTAINER="serverless-mail-send-ministack"
# The deployed Lambda runs in a sibling container attached to DOCKER_NETWORK and reaches
# ministack by its container name on that network (see ministack docs "Networking").
SES_ENDPOINT_OVERRIDE="${SES_ENDPOINT_OVERRIDE:-http://${MINISTACK_CONTAINER}:4566}"

CDK="npx --yes aws-cdk@latest"

# Detect the build/host architecture so the native binary matches the Lambda runtime
# container (avoids slow qemu emulation when host and Lambda architectures differ).
case "$(uname -m)" in
  arm64|aarch64) LAMBDA_ARCH="arm64" ;;
  *)             LAMBDA_ARCH="x86_64" ;;
esac

# ---------------------------------------------------------------------------------------
# Output helpers
# ---------------------------------------------------------------------------------------
log()  { printf '\n\033[1;34m==> %s\033[0m\n' "$*"; }
warn() { printf '\033[1;33m%s\033[0m\n' "$*" >&2; }
fail() { printf '\n\033[1;31mERROR: %s\033[0m\n' "$*" >&2; exit 1; }

# ---------------------------------------------------------------------------------------
# Native Lambda package
#
# The Lambda runs on the provided.al2023 custom runtime, which requires a native build
# whose zip contains a `bootstrap` executable. A JVM build also produces target/function.zip
# (exploded classes, no bootstrap) and would fail in the Lambda RIE with
# Runtime.InvalidEntrypoint, so we explicitly verify the artifact is a native build.
# ---------------------------------------------------------------------------------------
is_native_zip() {
  [[ -f "${FUNCTION_ZIP}" ]] || return 1
  unzip -l "${FUNCTION_ZIP}" 2>/dev/null | grep -qE '[[:space:]]bootstrap$'
}

build_native() {
  log "Building native Lambda package (${LAMBDA_ARCH})"
  ( cd "${REPO_ROOT}" && ./mvnw -B package -Dnative -DskipTests )
}

# ensure_native_zip <auto|force|never>
# Ensures target/function.zip is a valid native build, building as directed by the mode.
ensure_native_zip() {
  local mode="${1:-auto}"
  local do_build="false"
  case "${mode}" in
    force) do_build="true" ;;
    never) do_build="false" ;;
    auto)  is_native_zip || do_build="true" ;;
    *) fail "ensure_native_zip: unknown mode '${mode}'" ;;
  esac

  if [[ "${do_build}" == "true" ]]; then
    build_native
  fi

  if ! is_native_zip; then
    if [[ -f "${FUNCTION_ZIP}" ]]; then
      fail "${FUNCTION_ZIP} is not a native build (no 'bootstrap' entry) — it looks like a JVM build. Rebuild the native package with: ./mvnw package -Dnative (or run without --no-build)."
    fi
    fail "Missing ${FUNCTION_ZIP}. Run with --build or build the native package first."
  fi
  log "Using native artifact: ${FUNCTION_ZIP} (Lambda arch: ${LAMBDA_ARCH})"
}

# ---------------------------------------------------------------------------------------
# ministack lifecycle
# ---------------------------------------------------------------------------------------
ministack_running() {
  curl -fsS "${AWS_ENDPOINT_URL}/_ministack/health" >/dev/null 2>&1
}

ministack_up() {
  log "Starting ministack"
  docker compose -f "${COMPOSE_FILE}" up -d

  log "Waiting for ministack to become healthy"
  local i
  for i in $(seq 1 60); do
    if ministack_running; then
      log "ministack is healthy"
      return 0
    fi
    [[ "${i}" -eq 60 ]] && fail "ministack did not become healthy in time"
    sleep 2
  done
}

ministack_down() {
  log "Tearing down ministack"
  docker compose -f "${COMPOSE_FILE}" down -v --remove-orphans >/dev/null 2>&1 || true
  rm -f "${OUTPUTS_FILE}"
}

ministack_logs() {
  docker compose -f "${COMPOSE_FILE}" logs "$@"
}

ministack_reset() {
  curl -fsS -X POST "${AWS_ENDPOINT_URL}/_ministack/reset" >/dev/null && log "ministack state reset"
}

# ---------------------------------------------------------------------------------------
# CDK deploy into ministack
# ---------------------------------------------------------------------------------------
cdk_deploy() {
  log "Bootstrapping CDK environment in ministack"
  ( cd "${INFRA_DIR}" && ${CDK} bootstrap "aws://${CDK_DEFAULT_ACCOUNT}/${CDK_DEFAULT_REGION}" --require-approval never )

  log "Deploying ${STACK_NAME} to ministack"
  ( cd "${INFRA_DIR}" && ${CDK} deploy --require-approval never \
      -c "sesEndpointOverride=${SES_ENDPOINT_OVERRIDE}" \
      -c "sesCredentialsType=default" \
      -c "lambdaArchitecture=${LAMBDA_ARCH}" \
      --outputs-file "${OUTPUTS_FILE}" )

  [[ -f "${OUTPUTS_FILE}" ]] || fail "CDK did not produce outputs file ${OUTPUTS_FILE}"
}

# ---------------------------------------------------------------------------------------
# API Gateway invoke URL resolution (ministack path-based form)
#
# Populates API_ID and STAGE from the deployed stack outputs. ministack renders the
# ApiUrl path stage segment as "<apiId>-<stage>", but the real stage name used by the
# data-plane path is just "<stage>", so the apiId prefix is stripped.
# ---------------------------------------------------------------------------------------
resolve_api() {
  [[ -f "${OUTPUTS_FILE}" ]] || fail "No stack outputs (${OUTPUTS_FILE}). Deploy first (e.g. 'up' or 'deploy')."
  local api_url
  api_url="$(python3 -c "import json; d=json.load(open('${OUTPUTS_FILE}')); print(d['${STACK_NAME}']['ApiUrl'])")"
  [[ -n "${api_url}" ]] || fail "Could not read ApiUrl from ${OUTPUTS_FILE}"

  read -r API_ID STAGE < <(python3 - "${api_url}" <<'PY'
import re, sys
url = sys.argv[1]
m = re.match(r"https?://([^.]+)\.execute-api\.[^/]+/([^/]+)/?", url)
if not m:
    sys.exit("Unexpected ApiUrl format: " + url)
api_id, stage = m.group(1), m.group(2)
prefix = api_id + "-"
if stage.startswith(prefix):
    stage = stage[len(prefix):]
print(api_id, stage)
PY
)
}

# invoke_url <path>  e.g. invoke_url v1/send
invoke_url() {
  resolve_api
  echo "${AWS_ENDPOINT_URL}/_aws/execute-api/${API_ID}/${STAGE}/${1#/}"
}

# ---------------------------------------------------------------------------------------
# SES inspection
# ---------------------------------------------------------------------------------------
ses_messages() {
  curl -fsS "${AWS_ENDPOINT_URL}/_ministack/ses/messages"
}
