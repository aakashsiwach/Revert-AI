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
- [ ] Java scaffold and module boundaries.
- [ ] Typed action contract and reversibility model.
- [ ] Lifecycle state machine and persistence interfaces.
- [ ] Allow/deny/approval policy result.
- [ ] Tests for invalid contracts and transitions.

Exit gate: core model tests pass and action semantics documented.

## Phase 2 — Capture, execute, verify
- [ ] PostgreSQL persistence and Flyway migrations.
- [ ] Before-state capture contract and safe sample.
- [ ] Execution adapter and idempotency.
- [ ] Explicit success/failure/partial/unknown outcome handling.
- [ ] Audit events and action receipt.
- [ ] Timeout and duplicate-request integration tests.

Exit gate: controlled demo action durably tracked and verified.

## Phase 3 — Recovery and compensation
- [x] Registered deterministic recovery handlers.
- [x] Read-only recovery plan preview endpoint (eligibility and connector conflict checks).
- [x] Preconditions and concurrency conflict checks (connector-specific).
- [x] Recovery authorization against authenticated owner and durable action receipt.
- [x] Recovery outcome persistence and audit; connector post-recovery verification contract with GitHub labels implementation.
- [x] Unit coverage for owner validation, conflict gating, preview non-mutation, and verified/unverified results.
- [x] Guarded retry after failed recovery with fresh checks; completed outcomes are cached.
- [x] Durable recovery attempt history with audit events.
- [x] Cross-process recovery execution locking with an expiring database lease.
- [ ] Recovery attempt idempotency keys, lease renewal, and connector-specific retry reconciliation.
- [ ] Full connector-level end-to-end tests and partial-state scenarios.

Exit gate: safe end-to-end recovery demo passes; unsafe recovery is refused.

## Phase 4 — Connector vertical slice and developer experience
- [x] Select one GitHub issue-label mutation and one restricted PostgreSQL demo-record mutation.
- [x] Document connector permissions and semantics.
- [x] Spring Boot starter configuration and extension points.
- [x] REST API and two connector examples (standalone example application remains planned).
- [x] Docker Compose and Quickstart documentation (validated against the current starter setup).
- [ ] CI build, tests, formatting, and dependency/security checks.

Exit gate: new developer can run example from clean checkout.

## Phase 5 — Open-source preview and design partners
- [ ] Publish accurate status and limitations.
- [ ] Usability tests with developers.
- [ ] Feedback from at least five relevant developers.
- [ ] Two pilot teams for non-production workflows.
- [ ] Track integration friction, safety gaps, and willingness to pay.

Exit gate: evidence guides next investment; roadmap revised from feedback.

## Phase 6 — Hardening and possible hosted offering
- [ ] Multi-user access control and tenant isolation.
- [ ] Secret/key management and encryption review.
- [ ] Retention, deletion, and export controls.
- [ ] Approval UI, policy administration, and audit export.
- [ ] Connector expansion based on user demand.
- [ ] Hosted service and pricing experiments.

## Priority
P0 correctness, safety, recovery semantics, security, reproducible tests.
P1 usable SDK/starter, sample, docs, CI.
P2 connector breadth, dashboard, hosted service.
Never prioritize breadth over a reliable, honest recovery model.