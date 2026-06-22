# serverless-mail-send

A REST API for sending email, compatible with the
[Proofpoint Secure Email Relay (SER) email-submission `send` operation](https://api-docs.ser.proofpoint.com/docs/email-submission/operations/send),
backed by **AWS SES**.

The service is built with [Quarkus](https://quarkus.io/), compiled to a GraalVM native
executable, and deployed to **AWS Lambda** behind **API Gateway** using **AWS CDK (Java)**.
Tests emulate AWS using [ministack](https://github.com/ministackorg/ministack).

## API

### `POST /v1/send`

Accepts a Proofpoint SER-compatible JSON body and sends the message via AWS SES.

```json
{
  "messageId": "optional-message-id",
  "subject": "Hello",
  "from": { "email": "sender@example.com", "name": "Sender" },
  "headers": { "from": { "email": "noreply@example.com", "name": "No Reply" } },
  "content": [
    { "body": "Plain text body", "type": "text/plain" },
    { "body": "<p>HTML body</p>", "type": "text/html" }
  ],
  "tos": [ { "email": "to@example.com", "name": "To" } ],
  "cc": [ { "email": "cc@example.com" } ],
  "bcc": [ { "email": "bcc@example.com" } ],
  "replyTos": [ { "email": "reply@example.com" } ],
  "attachments": [
    {
      "content": "<base64-encoded-bytes>",
      "disposition": "attachment",
      "type": "text/plain",
      "filename": "note.txt"
    }
  ]
}
```

Required fields: `subject`, `from`, `headers.from`, `content` (at least one part),
`tos` (at least one), and `replyTos` (may be an empty list). `cc`, `bcc`, `attachments`
and `messageId` are optional. Inline attachments use `"disposition": "inline"` together
with an `id` that is referenced as the MIME `Content-ID`.

#### Success — `200`

```json
{ "message_id": "<ses-message-id>", "reason": "accepted", "request_id": "<uuid>" }
```

#### Errors

Proofpoint SER-style body `{ "reason": ..., "request_id": ... }` with status codes
`400` (validation / malformed body), `413` (payload too large), `429`, and `500`.

> **Note:** Authentication is handled at the API Gateway layer (API key, IAM, or a custom
> authorizer); the application itself does not implement the Proofpoint token endpoint.

## Configuration

| Property | Env var | Default | Description |
| --- | --- | --- | --- |
| `quarkus.ses.aws.region` | `AWS_REGION` | `ap-southeast-2` | SES region |
| `quarkus.ses.endpoint-override` | `SES_ENDPOINT_OVERRIDE` | _(none)_ | Override the SES endpoint (e.g. ministack) |
| `quarkus.ses.aws.credentials.type` | `SES_CREDENTIALS_TYPE` | `default` | AWS credentials provider |
| `mail.max-message-bytes` | `MAIL_MAX_MESSAGE_BYTES` | `10485760` | Max request body size before `413` |

SES requires verified sender identities; production sending also requires moving the
account out of the SES sandbox.

## Running in dev mode

```shell
./mvnw quarkus:dev
```

## Testing

```shell
./mvnw verify
```

Integration tests start a **ministack** container via Testcontainers, point the SES client
at it, send a message through `POST /v1/send`, and assert the captured email through
ministack's `/_ministack/ses/messages` inspection endpoint. **Docker is required.**

## Building the native Lambda package

The `native` profile builds the image inside a builder container by default, so only
**Docker** is required (no local GraalVM):

```shell
./mvnw package -Dnative
```

If you have a local GraalVM with `native-image` installed and prefer to build on the host:

```shell
./mvnw package -Dnative -Dquarkus.native.container-build=false
```

This produces `target/function.zip` (containing the `bootstrap` executable) for the
`provided.al2023` custom Lambda runtime.

## Deploying with CDK

The CDK app lives in [`infra/`](infra) and provisions the Lambda, API Gateway, IAM SES
permissions and a log group. Build the native package first so `target/function.zip`
exists.

```shell
# 1. Build the Lambda package
./mvnw package -Dnative

# 2. Synthesize / deploy the stack
cd infra
npx aws-cdk synth
npx aws-cdk deploy
```

The stack outputs the API base URL; send requests to `{ApiUrl}v1/send`.

## Related guides

- [Quarkus Amazon Lambda (REST)](https://quarkus.io/guides/amazon-lambda-http)
- [Quarkus Amazon Services (SES)](https://docs.quarkiverse.io/quarkus-amazon-services/dev/amazon-ses.html)
- [AWS CDK (Java)](https://docs.aws.amazon.com/cdk/v2/guide/work-with-cdk-java.html)
