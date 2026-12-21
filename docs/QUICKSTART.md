# Quickstart: guarded GitHub issue-label mutation

This starter exposes a guarded action lifecycle API and registers one connector: setting GitHub issue labels.

## Prerequisites

- Java 21 and Maven, or Docker with Compose
- PostgreSQL (Compose starts one locally)
- A GitHub token with permission to read and update labels for the target repository
- A base64-encoded 32-byte AES key for snapshot encryption
- API username and a password of at least 16 characters

Generate a local snapshot key:

```bash
openssl rand -base64 32
```

Set the values in your shell or a local, untracked environment file:

```bash
export REVERT_AI_API_USERNAME="local-user"
export REVERT_AI_API_PASSWORD="<at-least-16-char-password>"
# Optional separate approver account; must use a different username
export REVERT_AI_APPROVER_USERNAME="reviewer"
export REVERT_AI_APPROVER_PASSWORD="<at-least-16-char-password>"
export REVERT_AI_GITHUB_TOKEN="<github-token>"
export REVERT_AI_STATE_ENCRYPTION_KEY="<base64-32-byte-key>"
export REVERT_AI_STATE_ENCRYPTION_KEY_ID="primary"
# Optional old decryption keys during rotation
# export REVERT_AI_STATE_ENCRYPTION_KEYS="old-key-id:<old-base64-key>"
export REVERT_AI_DB_PASSWORD="<strong-local-database-password>"
```

### External OIDC/JWT authentication

For deployments using an identity provider, configure issuer and audience instead of HTTP Basic credentials. The issuer must publish standard OIDC discovery/JWKS metadata; tokens must contain a `roles` claim (`API`, `APPROVER`) or recognized `groups` claim. The JWT subject is the actor identity.

```bash
export REVERT_AI_JWT_ISSUER_URI="https://id.example.com/issuer"
export REVERT_AI_JWT_AUDIENCE="revert-ai-api"
```

The resource server validates signature, issuer, standard token time claims, and audience. Role mapping and user lifecycle remain owned by your identity provider. JWT authentication does not currently provide tenant isolation in the database model; do not use a shared multi-customer deployment until tenant IDs are enforced end-to-end.

Do not commit secrets. Use a secret manager and a managed database in deployed environments. Losing the encryption key makes captured snapshots unrecoverable.

## Start

```bash
docker compose up --build
```

Health check:

```bash
curl http://localhost:8080/api/v1/health
```

## Discover registered action contracts

List the configured action IDs and their risk/reversibility/capture/approval metadata (handler code and secrets are never exposed):

```bash
curl -u "$REVERT_AI_API_USERNAME:$REVERT_AI_API_PASSWORD" \
  http://localhost:8080/api/v1/actions
```

## Request a guarded action

The registered action ID is `github.issue.labels.set`. The API derives the actor from HTTP Basic authentication. A successful response includes the durable `recordId` in its `evidence` object; use it for receipt, audit, and recovery-status endpoints. The handler fetches current issue labels, encrypts and persists the before-state, then calls GitHub to set the requested labels.

```bash
curl -u "$REVERT_AI_API_USERNAME:$REVERT_AI_API_PASSWORD" \
  -X POST http://localhost:8080/api/v1/actions/execute \
  -H "Content-Type: application/json" \
  -d '{
    "requestId": "8a7a3c0a-8df7-4c93-87c2-0a4c4e85bd19",
    "actionDefinitionId": "github.issue.labels.set",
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

If policy requires approval, the response has `APPROVAL_PENDING` and an `approvalId`. The authenticated user decides through:

```bash
curl -u "$REVERT_AI_API_USERNAME:$REVERT_AI_API_PASSWORD" \
  -X POST http://localhost:8080/api/v1/approvals/<approvalId>/decision \
  -H "Content-Type: application/json" \
  -d '{"approve":true,"reason":"Reviewed requested change"}'
```

Then repeat the original action request with the same request ID and idempotency key to resume. The execution service checks the stored approval and only then runs the handler.

Recovery:

```bash
curl -u "$REVERT_AI_API_USERNAME:$REVERT_AI_API_PASSWORD" \
  -X POST http://localhost:8080/api/v1/actions/recover \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: recovery-issue-123-v1" \
  -d '<same original action request JSON>'
```

Reuse the same `Idempotency-Key` to replay a recorded recovery attempt without rerunning its connector handler. Use a new key only for a deliberate retry after a failed attempt has passed fresh conflict and safety checks. Keys are 1-128 characters from letters, digits, dot, underscore, colon, or hyphen.

Preview recovery first (read-only):

```bash
curl -u "$REVERT_AI_API_USERNAME:$REVERT_AI_API_PASSWORD" \
  -X POST http://localhost:8080/api/v1/actions/recover/preview \
  -H "Content-Type: application/json" \
  -d '<same original action request JSON>'
```

The preview checks the durable owner/action/target receipt, original execution result, snapshot availability, registered recovery handler, and connector conflict check. It does not mutate the target or persist a recovery result. Recovery itself repeats the checks to reduce time-of-check/time-of-use risk. For GitHub issue labels, recovery verifies current labels still match the intended action result; if newer edits are detected, it refuses to overwrite them. After restore it reads labels again and reports whether they match the captured before-state.

## Read recovery attempt history

List every recorded recovery attempt for an action, including failed and verified results. The endpoint is owner-scoped and returns 404 when there are no attempts or the record is not owned by the caller.

```bash
curl -u "$REVERT_AI_API_USERNAME:$REVERT_AI_API_PASSWORD" \
  http://localhost:8080/api/v1/actions/<recordId>/recovery/attempts
```

Each entry includes attempt ID, completion, exact-restore flag, verification flag, result message, and timestamp. Attempt rows are append-only; the current recovery outcome endpoint reports the latest result.

## Guarded PostgreSQL demo mutation

The second sample connector is intentionally restricted to the dedicated `revert_ai_demo_item` table; it does not accept arbitrary SQL or table names. Insert a demo row (replace the UUID with one you generate):

```sql
INSERT INTO revert_ai_demo_item (id, value)
VALUES ('11111111-1111-4111-8111-111111111111', 'initial');
```

Then execute a guarded update through the same action API:

```bash
curl -u "$REVERT_AI_API_USERNAME:$REVERT_AI_API_PASSWORD" \
  -X POST http://localhost:8080/api/v1/actions/execute \
  -H "Content-Type: application/json" \
  -d '{
    "requestId": "22222222-2222-4222-8222-222222222222",
    "actionDefinitionId": "postgres.demo.record.update",
    "target": "demo-item:11111111-1111-4111-8111-111111111111",
    "idempotencyKey": "demo-item-update-v1",
    "payload": {
      "itemId": "11111111-1111-4111-8111-111111111111",
      "value": "updated by agent"
    }
  }'
```

The connector captures the prior value, updates only the matching row with a parameterized query, checks the current value before recovery, and verifies that recovery restored the captured value. If a human or another process edits the row after the action, the conflict check refuses to overwrite that newer value.

## Security notes

The starter uses configured HTTP Basic authentication and derives action/approver identity from the authenticated principal. The action API user is single-user by default; an optional separate in-memory `ROLE_APPROVER` account can be configured to make approvals usable. The requester account can call action endpoints; only the separate approver account can decide approval requests. This is not tenant-aware account management. OIDC/JWT issuer, audience, and role validation are supported; configure tenant isolation if hosting multiple customers, plus secret management, TLS, retention controls, and an independent security review before production exposure.

## Read an action receipt

Use the action record UUID returned by the execution layer to retrieve a minimal receipt. The API only returns records owned by the authenticated principal; unknown IDs and records belonging to another user return 404.

```bash
curl -u "$REVERT_AI_API_USERNAME:$REVERT_AI_API_PASSWORD" \
  http://localhost:8080/api/v1/actions/<recordId>
```

The receipt includes action ID, target, lifecycle status, risk/reversibility classification, creation time, and outcome message. It intentionally excludes the raw action payload, credentials, and captured before-state.

## Read an action audit timeline

Retrieve the metadata-only lifecycle timeline for an action record owned by the authenticated user. Missing and foreign records both return 404.

```bash
curl -u "$REVERT_AI_API_USERNAME:$REVERT_AI_API_PASSWORD" \
  http://localhost:8080/api/v1/actions/<recordId>/audit
```

The response lists event ID, event type, actor, and timestamp in append order. Event detail JSON is intentionally excluded so the endpoint cannot expose policy details, snapshot references, or arbitrary event metadata.

## Read recovery status

Retrieve the durable recovery outcome for an action after a recovery request, including after the service restarts. The endpoint validates that the authenticated user owns the original action receipt. Missing records, records owned by someone else, and records without a stored recovery result all return 404.

```bash
curl -u "$REVERT_AI_API_USERNAME:$REVERT_AI_API_PASSWORD" \
  http://localhost:8080/api/v1/actions/<recordId>/recovery
```

The response contains `completed`, `exactRestore`, `verified`, and a concise message. `verified` is true only when the registered connector's post-recovery check confirms the target matches the captured before-state. Other handlers default to unverified until they implement this contract. Failed/blocked recovery requests are recorded as attempts and can be retried only after fresh checks; completed outcomes are returned without rerunning the handler. Unauthorized recovery requests do not write to the owner's recovery history.

 
## Verify audit integrity

New audit events are protected by a per-action SHA-256 hash chain. Verify the chain for an owned receipt:

```bash
curl -u "$REVERT_AI_API_USERNAME:$REVERT_AI_API_PASSWORD" \
  http://localhost:8080/api/v1/actions/<recordId>/audit/integrity
```

The result reports whether hashed events are valid and how many were verified. Legacy audit events written before the hash-chain migration are not retroactively protected; the chain is not externally anchored against a database administrator rewriting the whole history.
