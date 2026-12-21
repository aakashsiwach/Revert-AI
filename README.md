# Revert AI

Safety, recovery, and audit infrastructure for AI agents that take real-world actions.

Revert AI helps agent builders classify action risk and reversibility, enforce pre-action policy, preserve recovery evidence, verify outcomes, and coordinate recovery or compensation where possible.

**Important:** Revert AI does not promise universal undo. Some actions are exactly reversible, some require compensating actions, and some are irreversible.

## Start here
- [AI_CONTEXT.md](AI_CONTEXT.md) — portable context and mandatory rules for every coding agent.
- [Product Specification](docs/PRODUCT_SPEC.md)
- [Architecture](docs/ARCHITECTURE.md)
- [Project Structure](docs/PROJECT_STRUCTURE.md)
- [Roadmap](docs/ROADMAP.md)
- [Development Guide](docs/DEVELOPMENT_GUIDE.md)
- [Decision Log](docs/DECISIONS.md)
- [Security Principles](docs/SECURITY.md)
- [Quickstart](docs/QUICKSTART.md)

## Current implementation status
Core execution and first persistence slice are present: action registry, conservative policy engine, guarded execution service with enforced durable lifecycle transitions, in-process idempotency caching plus durable fingerprint validation and cross-process execution leases, required before-state capture, execution outcome handling, PostgreSQL action-record/audit persistence, JDBC lifecycle writes with SHA-256 request fingerprint checks that map duplicate idempotency keys to the canonical receipt and reject payload changes, plus a cross-process execution lease, AES-GCM encrypted before-state snapshots with persisted key IDs and a configurable decryption key ring for key rotation (requires a base64 32-byte `REVERT_AI_STATE_ENCRYPTION_KEY`), durable approval request/decision tracking with self-approval prevention and expiry plus a distinct optional in-memory approver role, guarded execution, recovery, and approval API endpoints; a GitHub issue-label connector with encrypted before-state capture and conflict checks; a constrained PostgreSQL demo-record connector that uses parameterized updates, captures prior value, refuses newer external edits, and verifies exact restoration; recovery orchestration that refuses unknown/irreversible actions, validates owner/action/target and original payload fingerprint against the durable receipt, and atomically persists recovery outcomes, attempt history, keyed recovery idempotency results, and per-action SHA-256 audit-chain events in PostgreSQL; actor-owned recovery status, read-only recovery preview, recovery attempt history, and audit integrity verification endpoints; connector-specific post-recovery verification persisted separately from the recovery execution result; and append-only recovery attempt history. Reusing a recovery `Idempotency-Key` replays its persisted result without rerunning the handler; a new key is required for a deliberate retry after fresh safety checks. Completed recovery results are cached to avoid blindly repeating an external mutation. Unauthorized requests cannot write recovery outcomes or attempt records. The GitHub issue-label connector verifies restored labels against the encrypted captured before-state; handlers without a verification implementation explicitly report unverified. Core unit tests cover recovery ownership, preview, and verification contracts. Spring Boot health endpoint, PostgreSQL/Flyway schema, Docker Compose, and CI scaffold are also present.

**Authentication:** Local HTTP Basic starter mode remains available. External OIDC/JWT resource-server mode validates issuer, signature, token time claims, and a required configured audience (`REVERT_AI_JWT_ISSUER_URI`, `REVERT_AI_JWT_AUDIENCE`); map issuer roles/groups to API or approver authorities as documented in [Security Principles](docs/SECURITY.md). **Known gaps:** production-grade tenant isolation (JWT subject identities are actor-scoped, but tenant IDs are not yet persisted or enforced), connector-specific attempt reconciliation and broader provider timeout/partial-state tests, additional connector coverage beyond the two starter examples, provider timeout/partial-state and broader end-to-end tests, and external anchoring of the per-action SHA-256 audit chain (legacy events are not retroactively protected). The current recovery API validates authenticated ownership and matches authenticated owner, action ID, target, and original request payload fingerprint against the durable receipt before calling a trusted recovery handler.

Use status labels: Implemented, Tested, Planned, Proposed, or Needs validation. Never describe a planned feature as shipped. CI runs PostgreSQL-backed Flyway and Maven verification; latest code still needs a fresh run after recent feature commits.

Production deployment gates and limitations: [Production Deployment Checklist](docs/PRODUCTION_CHECKLIST.md).
