# Production Deployment Checklist

This checklist is a release gate, not a claim that the starter is already production-ready. The current implementation is a single-deployment safety/recovery service with actor-scoped records and starter connectors.

## Required before internet exposure

- [ ] Use OIDC/JWT mode with a dedicated issuer, audience, short-lived tokens, MFA for approvers, and a reviewed role mapping.
- [ ] Put the service behind TLS termination and a network/API gateway with rate limits and request-size limits.
- [ ] Store database, connector, and encryption secrets in a managed secret store; never use Compose demo secrets.
- [ ] Use a dedicated least-privilege PostgreSQL account, private network, encrypted backups, tested restore procedures, and connection limits.
- [ ] Configure tenant isolation before hosting multiple customers. JWT authentication does not add tenant IDs or tenant-scoped database queries.
- [ ] Define data retention, snapshot expiration, deletion, export, and legal-hold rules before storing customer payloads.
- [ ] Establish operational key rotation for the AES-GCM snapshot key ring. Keep old decryption keys until retained snapshots are expired or re-encrypted; losing a key makes those snapshots unrecoverable.
- [ ] Decide what audit evidence must be externally anchored. The current per-action SHA-256 chain detects ordinary row edits/deletions but does not stop a database administrator from rewriting the entire chain; pre-migration events are not retroactively hashed.
- [ ] Set provider-specific timeout, retry, and reconciliation runbooks. A timeout after a mutating request is an uncertain outcome, not proof that the provider did nothing.
- [ ] Configure monitoring/alerting for UNKNOWN_OUTCOME, recovery lease loss, approval expiry, connector failures, database errors, and audit-integrity failures.
- [ ] Perform threat modeling, penetration testing, dependency review, incident-response rehearsal, and an independent security review.
- [ ] Confirm every connector has least-privilege credentials, safe conflict checks, explicit exact-restore vs compensation semantics, and provider-side verification.

## Current starter safeguards

- OIDC/JWT issuer, signature, time, and required audience validation; API/approver roles.
- Owner-scoped action, recovery, audit, and integrity endpoints.
- Durable request and recovery idempotency, cross-process leases with renewal, and guarded retries.
- AES-GCM snapshots with key IDs, old-key decryption key ring, and action-record ID associated data.
- Per-action SHA-256 audit hash chain and owner-scoped verification.
- GitHub connector connect/response timeouts and explicit uncertain-outcome handling.
- Non-root application container, read-only root filesystem in Compose, dropped capabilities, no-new-privileges, localhost-only published ports, and required local secrets.
- CI validates Maven/PostgreSQL integration tests, container image build, and Compose configuration.

## Not currently included

Tenant-aware persistence and authorization, managed secret-store integration, automated retention/deletion/export, external audit-chain anchoring, a reviewer/policy UI, broad provider reconciliation, and a hosted control plane.
