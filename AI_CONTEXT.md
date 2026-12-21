# Revert AI — Canonical Context for AI and Development Tools

**Read this file before planning, coding, reviewing, testing, or changing product direction.**

This file is portable context for any chat or coding agent. It links the canonical documents so work can continue across tools without losing intent.

## Product in one sentence
Revert AI is a Java/Spring Boot-native safety and recovery layer for AI agents performing consequential actions across APIs and data systems: it classifies reversibility, enforces pre-action policy, captures recovery evidence, verifies execution, and coordinates rollback or compensation where possible.

## Problem
Agents can mutate systems, but developers need dependable answers to: what can change; whether it is reversible; what must be captured first; whether a timed-out action actually succeeded; whether recovery would overwrite newer changes; whether approval is required; and what evidence proves the outcome.

## Product promise and boundary
Promise action safety, recoverability planning, and auditable recovery—not universal undo or guaranteed recovery.

Action reversibility classes:
- REVERSIBLE: exact restoration may be possible if required state and preconditions remain available.
- COMPENSATABLE: original effect cannot be erased; a separate corrective action can mitigate or offset it.
- IRREVERSIBLE: no reliable automated recovery is available; warn, block, or require approval by policy.
- UNKNOWN: insufficient contract/evidence; handle conservatively.

Execution outcome is a separate dimension: SUCCEEDED, FAILED, PARTIAL, or UNKNOWN_OUTCOME. Never conflate outcome with reversibility.

## Initial users
- Java/Spring Boot teams integrating agents into workflows.
- Agent developers needing guardrails around GitHub, PostgreSQL, and SaaS mutations.
- Platform/security teams needing policy, history, and recovery evidence.

## Technical direction and current implementation
- Java 21 and Spring Boot 3.x; confirm versions during scaffold.
- Spring Boot starter / SDK as primary developer experience.
- PostgreSQL for durable action and recovery metadata.
- Flyway for schema migration.
- REST API and a demo application.
- GitHub and PostgreSQL as initial connector candidates; keep scope narrow.
- Docker local development and CI.
- Deterministic action contracts and recovery handlers.

## MVP intent
1. Register action contracts with effects, risk, reversibility, and recovery handler.
2. Evaluate policy before execution: allow, deny, or require approval.
3. Capture declared before-state/recovery data.
4. Persist action lifecycle and correlation/idempotency IDs.
5. Execute through a controlled adapter or explicit wrapper.
6. Verify outcome, including partial and unknown outcomes.
7. Generate recovery plans from registered handlers.
8. Check preconditions/conflicts and execute recovery safely.
9. Produce append-only audit history and machine-readable receipts.
10. Provide tests, docs, example app, and CI.

## Non-goals for MVP
- Universal undo for arbitrary external APIs.
- Autonomous recovery of financial transfers or irreversible actions.
- Replacing Temporal, workflow engines, database backups, Git, or provider audit logs.
- General-purpose agent orchestration framework.
- Broad dashboard before core is proven.
- Compliance certification claims without formal evidence.

## Source-of-truth order
1. This file for project intent and agent operating rules.
2. Product Specification for requirements and MVP boundary.
3. Architecture for technical contracts and boundaries.
4. Decision Log for accepted/superseded decisions.
5. Roadmap for sequence and gates.
6. Issues, source code, and tests for actual implementation status.

If documents conflict, report the discrepancy and do not guess. Code does not automatically change product intent.

## Rules for every AI coding agent
- Read this file and linked docs before making changes.
- Do not silently expand scope.
- Never claim a feature is implemented unless source and tests prove it.
- Preserve exact rollback vs compensation vs irreversible semantics.
- Never execute external mutation/recovery without explicit policy and authorization.
- Design for idempotency, concurrency, partial failure, timeout, and unknown outcome.
- Minimize sensitive snapshots; never store secrets in logs or receipts.
- Make small testable changes and add tests for behavior changes.
- Run relevant build, tests, formatting, static/security checks; report exact commands/results.
- If a check cannot run, state why.
- Update docs, decision log, and roadmap only when behavior/decisions actually change.
- Mark unresolved choices NEEDS DECISION; do not fabricate decisions.
- Final task report must include changed files, behavior, checks/results, limitations, next milestone, and docs status.
- Do not change product direction without an explicit decision in docs/DECISIONS.md.

## Current stage
Stage 1: core safety and persistence vertical slice implemented in source with tests and CI verification. Existing capabilities include guarded action execution, conservative reversibility/policy handling that requires approval for irreversible actions and denies impossible rollback-snapshot guarantees, encrypted before-state snapshots, durable PostgreSQL lifecycle and audit records with enforced action status transitions, request fingerprint deduplication that maps duplicate calls to the canonical receipt and rejects changed payloads, plus cross-process execution leases, authenticated action catalog discovery plus actor-scoped receipt/audit/recovery-status/recovery-attempt-history APIs, approval tracking, a GitHub issue-label connector with conflict checks and a constrained PostgreSQL demo-record connector with parameterized writes, snapshot restore, conflict protection, and post-recovery verification. Recovery status is only returned to the authenticated owner of the original receipt. Recovery is limited to trusted registered handlers, refuses unknown/irreversible actions, requires successful/partial outcomes and required snapshots, performs a handler conflict check, validates durable receipt ownership plus action/target/request-payload fingerprint consistency when persistence is configured, and atomically records recovery result metadata (completed, exact restore, independently verified), attempt history, and audit events in PostgreSQL. Recovery preview is read-only and checks ownership, execution status, snapshot availability, handler registration, and current conflict state. Recovery repeats checks before mutation. The GitHub issue-label connector performs post-recovery verification against the captured before-state; other handlers default to unverified. Successful recovery results are returned after restart to avoid rerunning handlers. Failed attempts may be retried only after fresh authorization, execution/snapshot checks, and connector conflict checks; each accepted recovery attempt is appended to a dedicated PostgreSQL history table and audit timeline. Durable recovery execution uses a 30-minute database lease that renews every 60 seconds while the handler is active, with owner-token validation and uncertain outcome reporting if renewal is lost. Recovery attempts accept an optional durable `Idempotency-Key`; reusing a key replays its stored outcome without rerunning the handler, and intentional retries after failure use a new key plus fresh safety checks. Unauthorized requests return without writing recovery status or history.

Current hardening also includes external OIDC/JWT issuer, signature, time, and audience validation with API/approver roles; AES-GCM snapshot key IDs, old-key decryption key ring, and action-ID associated data; a per-action SHA-256 audit chain plus owner-scoped integrity verification; 5-second GitHub connect and 20-second response timeouts; non-root container defaults, localhost-only Compose ports, required local secrets, and CI checks for Maven/PostgreSQL, Docker image build, and Compose configuration. Latest verified full build/test/container check is recorded in GitHub Actions; rerun after the newest commits before claiming current HEAD green.\n\nNext milestones: connector-specific timeout/partial-state reconciliation; tenant-aware database isolation if multi-customer hosting is pursued; secret-manager integration and operational key-rotation procedures; retention, deletion, and export controls; external audit-chain anchoring; broader connector E2E tests, formatting/lint enforcement, approval UI, and starter ergonomics. Keep implementation claims tied to source and tests.