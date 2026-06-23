#!/usr/bin/env bash
#
# Persistent local development environment.
#
# Reuses the SAME mechanism as the integration test (infra/integration/lib.sh): it builds
# the Quarkus native Lambda, runs ministack via docker-compose, and deploys the CDK stack
# (infra/) into ministack with SES pointed at the emulator. Unlike integration-deploy.sh,
# this is long-running: it leaves ministack and the deployed stack up so you can iterate,
# and provides convenience subcommands instead of a one-shot smoke test + teardown.
#
# Usage:
#   infra/integration/local-env.sh <command> [options]
#
# Commands:
#   up [--build|--no-build]   Build native (if needed) + start ministack + deploy the stack.
#   deploy [--build|--no-build]
#                             Redeploy the stack to an already-running ministack.
#   redeploy                  Force a fresh native build and redeploy (= deploy --build).
#   url [PATH]                Print the API Gateway invoke URL (default PATH: v1/send).
#   send [FILE]              POST a /v1/send request (sample payload, or JSON from FILE / stdin).
#   ses                      Show emails captured by ministack SES.
#   reset                    Reset ministack state (clears captured SES messages, etc.).
#   logs [args...]           Tail ministack container logs (passes args to docker compose logs).
#   status                   Report ministack health and whether the stack is deployed.
#   down                     Stop ministack and remove its volumes.
#
# Requirements: Docker, a JDK (SDKMAN Java 25), Node.js/npx (for the CDK CLI), python3.
#
set -euo pipefail

# Use a dedicated outputs file for the local env, then load the shared mechanism.
OUTPUTS_FILE="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)/infra/local-outputs.json"
# shellcheck source=infra/integration/lib.sh
source "$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)/lib.sh"

usage() { sed -n '2,33p' "${BASH_SOURCE[0]}"; }

# Parse an optional --build/--no-build flag from the remaining args, defaulting to auto.
parse_build_mode() {
  BUILD_MODE="auto"
  for a in "$@"; do
    case "${a}" in
      --build)    BUILD_MODE="force" ;;
      --no-build) BUILD_MODE="never" ;;
      *) fail "Unknown option: ${a}" ;;
    esac
  done
}

require_ministack() {
  ministack_running || fail "ministack is not running. Start it first with: $(basename "$0") up"
}

print_endpoints() {
  local base
  base="$(invoke_url '')"
  log "Local environment ready"
  printf '  ministack endpoint : %s\n' "${AWS_ENDPOINT_URL}"
  printf '  API Gateway base   : %s\n' "${base%/}"
  printf '  Send endpoint      : %s\n' "$(invoke_url v1/send)"
  printf '  Swagger UI         : %s\n' "$(invoke_url q/swagger-ui/)"
  printf '  OpenAPI doc        : %s\n' "$(invoke_url q/openapi)"
  printf '\nTry it:\n  %s send\n  %s ses\n' "$(basename "$0")" "$(basename "$0")"
}

cmd_up() {
  parse_build_mode "$@"
  ensure_native_zip "${BUILD_MODE}"
  ministack_up
  cdk_deploy
  print_endpoints
}

cmd_deploy() {
  parse_build_mode "$@"
  require_ministack
  ensure_native_zip "${BUILD_MODE}"
  cdk_deploy
  print_endpoints
}

cmd_url() {
  invoke_url "${1:-v1/send}"
}

cmd_send() {
  require_ministack
  local target body
  target="$(invoke_url v1/send)"
  if [[ -n "${1:-}" ]]; then
    body="$(cat "$1")"
  elif [[ ! -t 0 ]]; then
    body="$(cat)"
  fi
  if [[ -z "${body:-}" ]]; then
    body=$(cat <<JSON
{
  "subject": "local-dev-$(date +%s)",
  "from": { "email": "sender@example.com", "name": "Sender" },
  "headers": { "from": { "email": "noreply@example.com", "name": "No Reply" } },
  "content": [
    { "body": "Plain text body", "type": "text/plain" },
    { "body": "<p>HTML body</p>", "type": "text/html" }
  ],
  "tos": [ { "email": "recipient@example.com", "name": "Recipient" } ],
  "replyTos": [ { "email": "reply@example.com" } ]
}
JSON
)
  fi
  log "POST ${target}"
  curl -sS --max-time 90 -X POST "${target}" \
    -H 'Content-Type: application/json' -d "${body}" | python3 -m json.tool 2>/dev/null \
    || warn "Response was not valid JSON (the Lambda may be cold-starting; retry)."
}

cmd_ses() {
  require_ministack
  ses_messages | python3 -m json.tool
}

cmd_reset() {
  require_ministack
  ministack_reset
}

cmd_logs() {
  ministack_logs "$@"
}

cmd_status() {
  if ministack_running; then
    log "ministack: healthy (${AWS_ENDPOINT_URL})"
  else
    log "ministack: not running"
    return 0
  fi
  if [[ -f "${OUTPUTS_FILE}" ]]; then
    printf '  stack deployed     : yes\n'
    printf '  API Gateway base   : %s\n' "$(invoke_url '' | sed 's:/$::')"
  else
    printf '  stack deployed     : no (run "%s deploy")\n' "$(basename "$0")"
  fi
}

cmd_down() {
  ministack_down
}

main() {
  local command="${1:-}"
  [[ $# -gt 0 ]] && shift || true
  case "${command}" in
    up)       cmd_up "$@" ;;
    deploy)   cmd_deploy "$@" ;;
    redeploy) cmd_deploy --build "$@" ;;
    url)      cmd_url "$@" ;;
    send)     cmd_send "$@" ;;
    ses)      cmd_ses ;;
    reset)    cmd_reset ;;
    logs)     cmd_logs "$@" ;;
    status)   cmd_status ;;
    down)     cmd_down ;;
    -h|--help|help|"") usage ;;
    *) echo "Unknown command: ${command}" >&2; usage; exit 2 ;;
  esac
}

main "$@"
