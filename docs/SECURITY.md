# Security and Safety Principles

Current implementation: the action API uses configured HTTP Basic authentication for a single in-memory requester account; an optional second in-memory `ROLE_APPROVER` account can be configured. Action routes require `ROLE_API`; approval decision routes require `ROLE_APPROVER`. The requester and approver must be distinct, and identities come from the authenticated principal. This is not a tenant-aware user directory or production identity provider. Before-state JSON is encrypted with AES-GCM using a 32-byte key supplied as base64 in `REVERT_AI_STATE_ENCRYPTION_KEY`. Action/audit/approval/recovery-attempt records are persisted in PostgreSQL. API error handling maps validation/idempotency/state conflicts to 400/409 and connector/persistence faults to 502/503 with explicit warnings that external effects may be uncertain; clients should reconcile provider state before retrying. Recovery is serialized across instances with a 30-minute lease; a lease can expire during a very long external handler, so recovery must always use provider-side conflict/version checks and post-action verification. Production hardening and threat-model review are still required.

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
- Receipts must not expose tokens, secrets, or private payloads.

## Threats to consider
Prompt injection bypass; malicious/compromised agent; over-scoped or leaked connector credentials; sensitive snapshot exposure; duplicate action after timeout; recovery overwriting newer changes; approval reused for changed action; inaccurate connector success report; unsafe or incompatible recovery handler.

## Required before production
Threat model and security review; multi-tenant authentication/authorization model; secret storage and rotation; snapshot encryption/access/retention/deletion; audit tamper-resistance; dependency/container scanning; connector permission matrix and sandbox tests; incident and recovery procedure.

This document is not a compliance certification or security guarantee.