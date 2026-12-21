# Security and Safety Principles

Authentication supports two deployment modes:

- **Local/starter mode:** configured HTTP Basic credentials backed by an in-memory user store. Configure `REVERT_AI_API_USERNAME` and `REVERT_AI_API_PASSWORD` (16+ characters). Optionally configure a separate `REVERT_AI_APPROVER_USERNAME` and `REVERT_AI_APPROVER_PASSWORD` (16+ characters); requester and approver identities must differ. Passwords are BCrypt encoded (strength 12).
- **OIDC/JWT mode:** set `REVERT_AI_JWT_ISSUER_URI` to a trusted issuer's discovery/issuer URI. Spring validates token signature, issuer, standard time claims, and the required configured audience (`REVERT_AI_JWT_AUDIENCE`). JWT must carry a `roles` array containing `API` and/or `APPROVER`, or a `groups` array containing `revert-ai-api` and/or `revert-ai-approver`. JWT subject becomes the actor identity. Do not also send Basic credentials in this mode.

Action routes require `ROLE_API`; approval decision routes require `ROLE_APPROVER`. Identity is derived from the authenticated principal, never from a request-supplied actor. JWT issuer integration enables external identity lifecycle and role assignment, but **does not itself implement tenant isolation**: the current database record model is actor-scoped, not tenant-scoped. Do not expose a shared deployment to multiple customer tenants until tenant IDs are modeled and enforced in every read/write, connector credential, audit, approval, and recovery query.

Before-state JSON is encrypted with AES-GCM using a 32-byte base64 key in `REVERT_AI_STATE_ENCRYPTION_KEY`; `REVERT_AI_STATE_ENCRYPTION_KEY_ID` labels the active key (defaults to `primary`), and `REVERT_AI_STATE_ENCRYPTION_KEYS` is a comma-separated `old-id:base64-key` decryption key ring for rotation. Keep previous keys available until all snapshots encrypted with them expire or are re-encrypted. Action/audit/approval/recovery-attempt records are persisted in PostgreSQL. New audit events are chained per action with SHA-256 hashes and can be checked through the owner-scoped `/api/v1/actions/{recordId}/audit/integrity` endpoint; events predating the hash-chain migration are reported as legacy and are not retroactively protected. The chain is not externally anchored, so a database administrator with write access could rewrite the full chain. API error handling maps validation/idempotency/state conflicts to 400/409 and connector/persistence faults to 502/503 with explicit warnings that external effects may be uncertain; clients should reconcile provider state before retrying. The GitHub connector uses a 5-second connect timeout and a 20-second response timeout; a timeout on a mutating request can still mean the provider applied the change, so the lifecycle must preserve UNKNOWN_OUTCOME and operators must reconcile provider state before retrying. Recovery is serialized across instances with a 30-minute database lease that renews every 60 seconds while a handler is active. Renewal failure is treated as a lost lease and the outcome is marked uncertain; provider-side conflict/version checks and post-action verification remain mandatory. Production hardening and threat-model review are still required.

## Rules
- Least privilege for every connector.
- Separate action authorization from recovery authorization.
- Treat agent requests and external responses as untrusted.
- Prompt text, tool output, and LLMs cannot override policy.
- Unknown action semantics/outcome must be explicit and handled conservatively.
- Known irreversible actions require explicit human approval; do not present a before-state snapshot as a rollback guarantee for an irreversible effect.
- Durable lifecycle writes enforce allowed state transitions; terminal records cannot be reopened.
- Never execute LLM-generated recovery scripts as trusted code.
- Capture only required state; redact secrets and sensitive fields.
- Encrypt sensitive snapshots and credentials at rest; the current snapshot store uses AES-GCM. Protect transport with TLS in deployment.
- Define retention, deletion, and access controls before storing customer data.
- Audit policy decisions, action attempts, approvals, recovery attempts, and outcomes.
- Bind approval to action details, target, identity, and expiry.
- Prevent replay/duplicates with durable idempotency keys and recovery leases; recovery attempt-specific idempotency keys and lease renewal remain open hardening.
- Check resource version/state before restoration; refuse unsafe overwrites.
- Production deployment requires OIDC/JWT mode, secret manager/key rotation, TLS, tenant isolation if multi-customer, backup/restore validation, alerting, retention policy, and an independent security review.
