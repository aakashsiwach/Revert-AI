# Roadmap and Milestone Gates

This is a milestone plan, not a day-by-day schedule. Repository baseline: active implementation in progress; source status is summarized in AI_CONTEXT.md and README.md.

## Phase 0 — Product definition and validation
- [x] Canonical context and product specification drafted in repository.
- [ ] Validate problem with target developers.
- [ ] Select first narrow workflow and connector operations.
- [ ] Decide execution interception and approval boundary.
- [ ] Record accepted decisions.

Exit gate: MVP boundary and first demo workflow agreed; unknowns documented.

## Phase 1 — Domain model and lifecycle
- [x] Java scaffold and module boundaries.
- [x] Typed action contract and reversibility model.
- [x] Lifecycle status model, persistence interfaces, and enforced transition guards that prevent terminal records from reopening.
- [x] Allow/deny/approval policy result with irreversible-action approval and impossible snapshot-denial rules.
- [x] Core contract, lifecycle, and policy unit tests.

Exit gate: core model tests pass and action semantics documented.

## Phase 2 — Capture, execute, verify
- [x] PostgreSQL persistence and Flyway migrations.
- [x] Before-state capture contract and safe connector examples.
- [x] Execution adapter, durable request fingerprint idempotency, and cross-process execution lease.
- [x] Explicit success/failure/partial/unknown outcome handling.
- [x] Audit events, actor-scoped action receipt, per-action SHA-256 hash chain, and owner-scoped integrity verification endpoint.
- [x] Duplicate-request and execution-lease persistence tests.
- [x] Unit test that handler timeout/exception yields UNKNOWN_OUTCOME and is not blindly retried.
- [x] GitHub connector connect/response timeouts and mocked 504 mutation-error propagation test (outcome remains uncertain; no blind retry).\n- [ ] Provider-specific timeout reconciliation and broader partial-state integration tests.

Exit gate: controlled demo action durably tracked and verified.

## Phase 3 — Recovery and compensation
- [x] Registered deterministic recovery handlers.
- [x] Read-only recovery plan preview endpoint (eligibility and connector conflict checks).
- [x] Preconditions and concurrency conflict checks (connector-specific).
- [x] Recovery authorization against authenticated owner and durable action receipt.
- [x] Atomic recovery outcome + attempt persistence and audit; connector post-recovery verification contract with GitHub labels implementation.
- [x] Unit coverage for owner validation, conflict gating, preview non-mutation, and verified/unverified results.
- [x] Guarded retry after failed recovery with fresh checks; completed outcomes are cached.
- [x] Durable recovery attempt history with audit events.
- [x] Cross-process recovery execution locking with an expiring database lease.
- [x] Recovery attempt idempotency keys with durable result replay (same key does not rerun handler).
- [x] Automatic 60-second lease renewal while a recovery handler is active, with owner-token enforcement and safe handling when renewal is lost.
- [ ] Connector-specific retry reconciliation and broader provider timeout/partial-state tests.
- [x] PostgreSQL connector lifecycle integration test: registered action → durable receipt → preview → recovery → verified outcome/history.
- [x] PostgreSQL approval-gated mutation integration test with distinct approver, self-approval rejection, resume, and recovery.
- [x] Mock-HTTP GitHub connector integration contract for capture → update → conflict check → restore → verify, including newer-edit refusal.
- [ ] Broader partial-state and provider timeout scenarios.

Exit gate: safe end-to-end recovery demo passes; unsafe recovery is refused.

## Phase 4 — Connector vertical slice and developer experience
- [x] Select one GitHub issue-label mutation and one restricted PostgreSQL demo-record mutation.
- [x] Document connector permissions and semantics.
- [x] Spring Boot starter configuration and extension points.
- [x] REST API and two connector examples (standalone example application remains planned).
- [x] Docker Compose and Quickstart documentation (validated against the current starter setup).
- [x] CI Java 21 build, unit/integration tests, and PostgreSQL/Flyway verification.
- [ ] Formatting/lint.
- [x] PR dependency review blocks high-severity dependency changes; scheduled Trivy filesystem scans publish SARIF findings (non-blocking report).

Exit gate: new developer can run example from clean checkout.

## Phase 5 — Open-source preview and design partners
- [ ] Publish accurate status and limitations.
- [ ] Usability tests with developers.
- [ ] Feedback from at least five relevant developers.
- [ ] Two pilot teams for non-production workflows.
- [ ] Track integration friction, safety gaps, and willingness to pay.

Exit gate: evidence guides next investment; roadmap revised from feedback.

## Phase 6 — Hardening and possible hosted offering
- [x] External OIDC/JWT issuer authentication with mandatory audience validation and API/approver role mapping; local Basic starter remains available.
- [ ] Tenant-aware identity and database isolation (actor-scoped records are not yet partitioned/enforced by tenant).
- [x] AES-GCM snapshot key IDs, old-key decryption key ring, and action-ID associated data; key rotation path tested.\n- [ ] External secret-manager integration, operational key rotation procedure, and encryption review.
- [ ] Retention, deletion, and export controls.
- [ ] Approval UI, policy administration, and audit export.
- [ ] Connector expansion based on user demand.
- [ ] Hosted service and pricing experiments.

## Priority
P0 correctness, safety, recovery semantics, security, reproducible tests.
P1 usable SDK/starter, sample, docs, CI.
P2 connector breadth, dashboard, hosted service.
Never prioritize breadth over a reliable, honest recovery model.