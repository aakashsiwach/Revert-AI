# Product Specification

Status: Draft baseline. Validate with design partners before treating demand or pricing as proven.

## Vision
Make consequential AI-agent actions safer by providing an action contract, policy gate, recovery evidence, outcome verification, and auditable recovery workflow across systems.

## User problem
Agents may delete or overwrite data, change permissions, update tickets, or trigger workflows. Existing frameworks can provide checkpoints, retries, logs, transactions, or provider-specific undo, but teams still need to reason across API boundaries and handle partial or uncertain outcomes. This gap is a hypothesis to validate, not a claim that no alternatives exist.

## Personas
### Agent developer
Declare effects, understand recovery semantics, add safety without building bespoke recovery for every integration, and test failure paths.

### Platform/security engineer
Set policies by risk, require approval, inspect receipts/audit trails, and control credentials and captured state.

### Operator/reviewer
Understand an action's effects and recovery options, approve or deny risky actions, and inspect status and conflicts.

## Core workflow
1. Agent requests a registered action.
2. Revert AI validates contract, policy, identity, and risk.
3. High-risk actions may wait for human approval.
4. Required before-state/recovery evidence is captured.
5. Action executes through a configured adapter.
6. Outcome is verified as success, failure, partial, or unknown.
7. Action record and receipt are persisted.
8. Recovery request triggers precondition/conflict checks and a registered handler.
9. Recovery is verified and audited.

## Action contract
Each action defines stable type/version, request schema, actor and target, declared effects, risk, reversibility class, capture requirements, execution handler, recovery/compensation handler, preconditions/postconditions, idempotency strategy, timeout behavior, approval requirement, and redaction/retention policy.

LLM classification may be advisory only; it cannot override a deterministic contract or policy.

## MVP must-have
- Java core and Spring Boot starter.
- Typed action contracts and registration.
- Policy evaluation: allow, deny, approval required.
- Risk and reversibility classification.
- Before-state capture interface and secure persistence.
- Durable lifecycle records.
- Execution adapter contract.
- Outcome verification and unknown-outcome handling.
- Recovery-plan generation from registered handlers.
- Controlled recovery with precondition and conflict checks.
- Idempotency and concurrency controls.
- Append-only audit trail and tamper-evident receipt design.
- PostgreSQL, Flyway, REST endpoints, Docker, CI, tests, docs, and example app.

## First demo
Choose one safe GitHub mutation and one PostgreSQL mutation in a demo-owned schema. Validate a complete lifecycle rather than building many shallow connectors. Avoid real irreversible operations in the first demo.

## Later, after core is stable
Approval queue/UI, connector registry, audit export, more framework integrations (including LangChain4j if valuable), dashboard, hosted control plane, and team collaboration.

## Out of scope
Universal arbitrary-action undo; automatically reversing financial transfers, sent email, public posts, or other irreversible effects; autonomous recovery without registered handlers and policy; multi-tenant SaaS before security/customer validation; unsubstantiated compliance claims.

## Functional requirements
- FR-01 Reject invalid or unregistered action contracts.
- FR-02 Evaluate policy before execution.
- FR-03 Return explicit policy decision and reason.
- FR-04 Capture required state or fail closed when capture is mandatory.
- FR-05 Persist lifecycle transitions and correlation IDs.
- FR-06 Distinguish success, failure, partial, and unknown outcome.
- FR-07 Deduplicate action/recovery requests with idempotency keys.
- FR-08 Generate recovery plans only from registered handlers.
- FR-09 Check recovery preconditions and detect concurrent changes.
- FR-10 Authorize recovery and approval-gated actions.
- FR-11 Record recovery attempts and results.
- FR-12 Redact secrets and sensitive payloads.
- FR-13 Provide a clear, testable Java SDK/API.
- FR-14 Test normal and failure/recovery lifecycle.

## Non-functional requirements
Security and least privilege; durable and idempotent operation; concurrency safety; structured observability; data minimization and retention controls; Spring Boot developer experience; modular, documented, versioned contracts.

## MVP technical exit criteria
End-to-end register → policy → capture → execute → verify → recover/compensate → receipt demo; tests for duplicate, timeout, partial failure, conflict, denial, and approval; unsafe recovery refused; build/CI green; quickstart works from clean checkout.

## Product validation hypotheses
Interview five or more relevant developers; find two pilot teams for non-production workflows; confirm a painful recurring safety/recovery problem and budget owner; validate connector/framework priority. Pricing remains unvalidated.

## Product language
Use recovery, compensation, reversibility classification, pre-action safety, verified outcome, audit receipt. Avoid “undo anything,” “guaranteed rollback,” “zero-risk agents,” or “fully autonomous safe recovery.”