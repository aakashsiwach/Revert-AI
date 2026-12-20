# Quickstart: guarded GitHub issue-label mutation

This starter exposes an action lifecycle API and registers one connector: setting GitHub issue labels.

## Prerequisites

- Java 21 and Maven, or Docker with Compose
- PostgreSQL (Compose starts one locally)
- A GitHub token with permission to read and update labels for the target repository
- A base64-encoded 32-byte AES key for snapshot encryption

Generate a local snapshot key:

```bash
openssl rand -base64 32
```

Set the values in your shell or a local, untracked environment file:

```bash
export REVERT_AI_GITHUB_TOKEN="<github-token>"
export REVERT_AI_STATE_ENCRYPTION_KEY="<base64-32-byte-key>"
export SPRING_DATASOURCE_URL="jdbc:postgresql://localhost:5432/revert_ai"
export SPRING_DATASOURCE_USERNAME="revert"
export SPRING_DATASOURCE_PASSWORD="revert"
```

Do not commit secrets. Use a secret manager and a managed database in deployed environments. Losing the encryption key makes captured snapshots unrecoverable.

## Start

```bash
docker compose up --build
```

Health check:

```bash
curl http://localhost:8080/api/v1/health
```

## Request a guarded action

The registered action ID is `github.issue.labels.set`. Provide an idempotency key and target context. The handler fetches the current issue labels, encrypts and persists the before-state, then calls GitHub to set the requested labels.

```bash
curl -X POST http://localhost:8080/api/v1/actions/execute \
  -H "Content-Type: application/json" \
  -d '{
    "requestId": "8a7a3c0a-8df7-4c93-87c2-0a4c4e85bd19",
    "actionDefinitionId": "github.issue.labels.set",
    "actor": "local-developer",
    "target": "owner/repository#123",
    "idempotencyKey": "labels-issue-123-v1",
    "payload": {
      "owner": "owner",
      "repo": "repository",
      "issueNumber": 123,
      "labels": ["triaged", "needs-review"]
    }
  }'
```

If policy requires approval, the response has `APPROVAL_PENDING` and an `approvalId`. Approvers decide through:

```bash
curl -X POST http://localhost:8080/api/v1/approvals/<approvalId>/decision \
  -H "Content-Type: application/json" \
  -d '{"decisionBy":"reviewer","approve":true,"reason":"Reviewed requested change"}'
```

Then repeat the original action request with the same request ID and idempotency key to resume. The execution service checks the stored approval and only then runs the handler.

Recovery:

```bash
curl -X POST http://localhost:8080/api/v1/actions/recover \
  -H "Content-Type: application/json" \
  -d '<same original action request JSON>'
```

Recovery verifies that current issue labels still match the action's intended result. If someone changed the labels afterwards, it refuses to overwrite those newer changes.

## Security limitation

The starter API does not yet authenticate callers or bind `actor` / `decisionBy` to a verified identity. **Do not expose these endpoints to the public internet.** Run behind an authenticated gateway or add application security before production use. This quickstart is for a local developer environment.
