#!/usr/bin/env bash
#
# Integration environment: build the Quarkus native Lambda, stand up ministack with
# Docker-based Lambda execution, deploy the CDK stack (infra/) into ministack, then run a
# full end-to-end smoke test (POST /v1/send through API Gateway -> assert the email is
# captured by ministack SES).
#
# The build/up/deploy/URL-resolution mechanism is shared with the persistent local dev
# environment (local-env.sh) via lib.sh, so both exercise an identical deployment.
#
# Usage:
#   infra/integration/integration-deploy.sh [--build] [--no-build] [--keep]
#
#   --build      Force a fresh native build of target/function.zip.
#   --no-build   Never build; require an existing *native* target/function.zip.
#   --keep       Leave ministack running (and skip teardown) for debugging.
#
# Requirements: Docker, a JDK (SDKMAN Java 25), Node.js/npx (for the CDK CLI), python3.
#
set -euo pipefail

# Use a dedicated outputs file for the integration run, then load the shared mechanism.
OUTPUTS_FILE="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)/infra/integration-outputs.json"
# shellcheck source=infra/integration/lib.sh
source "$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)/lib.sh"

# ---------------------------------------------------------------------------------------
# Flags
# ---------------------------------------------------------------------------------------
BUILD="auto"
KEEP="false"
for arg in "$@"; do
  case "${arg}" in
    --build)    BUILD="force" ;;
    --no-build) BUILD="never" ;;
    --keep)     KEEP="true" ;;
    -h|--help)  sed -n '2,21p' "${BASH_SOURCE[0]}"; exit 0 ;;
    *) echo "Unknown argument: ${arg}" >&2; exit 2 ;;
  esac
done

# ---------------------------------------------------------------------------------------
# Teardown
# ---------------------------------------------------------------------------------------
cleanup() {
  local code=$?
  if [[ "${code}" -ne 0 ]]; then
    log "Failure detected (exit ${code}); dumping ministack logs"
    ministack_logs --no-color 2>/dev/null | tail -200 || true
  fi
  if [[ "${KEEP}" == "true" ]]; then
    log "Leaving ministack running (--keep). Endpoint: ${AWS_ENDPOINT_URL}"
    rm -f "${OUTPUTS_FILE}"
  else
    ministack_down
  fi
  exit "${code}"
}
trap cleanup EXIT

# ---------------------------------------------------------------------------------------
# 1. Build the native Lambda package  2. Start ministack  3. Deploy the CDK stack
# ---------------------------------------------------------------------------------------
ensure_native_zip "${BUILD}"
ministack_up
cdk_deploy

# ---------------------------------------------------------------------------------------
# 4. Resolve the API Gateway invoke URL (ministack path-based form)
# ---------------------------------------------------------------------------------------
INVOKE_URL="$(invoke_url v1/send)"
log "API Gateway invoke URL: ${INVOKE_URL}"
log "Swagger UI: $(invoke_url q/swagger-ui/)"
log "OpenAPI doc: $(invoke_url q/openapi)"

# ---------------------------------------------------------------------------------------
# 5. End-to-end smoke test: POST /v1/send through API Gateway
# ---------------------------------------------------------------------------------------
SUBJECT="integration-smoke-$(date +%s)-$RANDOM"
RECIPIENT="recipient@example.com"
SENDER="sender@example.com"
REQUEST_BODY=$(cat <<JSON
{
  "subject": "${SUBJECT}",
  "from": { "email": "${SENDER}", "name": "Sender" },
  "headers": { "from": { "email": "noreply@example.com", "name": "No Reply" } },
  "content": [
    { "body": "Plain text body", "type": "text/plain" },
    { "body": "<p>HTML body</p>", "type": "text/html" }
  ],
  "tos": [ { "email": "${RECIPIENT}", "name": "Recipient" } ],
  "replyTos": [ { "email": "reply@example.com" } ]
}
JSON
)

log "Invoking POST /v1/send (allowing for native Lambda cold start)"
HTTP_STATUS=""
RESPONSE_BODY=""
for attempt in $(seq 1 10); do
  RESPONSE="$(curl -sS --max-time 90 -o /tmp/integration-resp.json -w '%{http_code}' \
      -X POST "${INVOKE_URL}" \
      -H 'Content-Type: application/json' \
      -d "${REQUEST_BODY}" || true)"
  HTTP_STATUS="${RESPONSE}"
  RESPONSE_BODY="$(cat /tmp/integration-resp.json 2>/dev/null || true)"
  if [[ "${HTTP_STATUS}" == "200" ]]; then
    break
  fi
  echo "  attempt ${attempt}: HTTP ${HTTP_STATUS:-<none>} (retrying)"
  sleep 5
done

[[ "${HTTP_STATUS}" == "200" ]] || fail "POST /v1/send returned HTTP ${HTTP_STATUS}: ${RESPONSE_BODY}"
echo "${RESPONSE_BODY}" | python3 -c "
import json,sys
d=json.load(sys.stdin)
assert d.get('reason')=='accepted', d
assert d.get('message_id'), d
assert d.get('request_id'), d
print('  send response OK:', json.dumps(d))
" || fail "Unexpected /v1/send response body: ${RESPONSE_BODY}"

# ---------------------------------------------------------------------------------------
# 6. Assert the email was captured by ministack SES
# ---------------------------------------------------------------------------------------
log "Verifying the email was captured by ministack SES"
CAPTURED="$(ses_messages)"
echo "${CAPTURED}" | python3 -c "
import json,sys
data=json.load(sys.stdin)
subject='${SUBJECT}'; recipient='${RECIPIENT}'; sender='${SENDER}'
msgs=[m for recs in data.get('messages',{}).values() for m in recs]
match=[m for m in msgs if m.get('Subject')==subject]
assert match, 'No SES message captured with subject %r. Captured: %s' % (subject, json.dumps(data))
m=match[0]
recips=m.get('To',[])
assert any(recipient in r for r in recips), 'Recipient %r not found in %s' % (recipient, recips)
assert sender in (m.get('Source') or ''), 'Sender %r not in Source %r' % (sender, m.get('Source'))
print('  SES capture OK: message_id=%s subject=%s to=%s' % (m.get('MessageId'), subject, recips))
" || fail "SES capture verification failed"

log "Integration test PASSED"
