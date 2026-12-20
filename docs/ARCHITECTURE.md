# Proposed Architecture

Status: Design proposal. Components described here are not confirmed implemented.

## Implemented in the starter\n- Spring Boot Java 21 application and REST execution/recovery endpoints.\n- Registered action metadata and trusted handler registry.\n- Conservative policy decisions with human approval request/decision and explicit same-request resume.\n- PostgreSQL action records, policy/outcome updates, and append-only audit events.\n- Durable idempotency key uniqueness with SHA-256 request-content fingerprint checks.\n- AES-GCM encrypted JSON before-state storage, requiring a configured base64 32-byte key.\n- GitHub issue-label action with before-state capture, set-label mutation, and current-state conflict check before restoration.\n- Unknown/irreversible recovery is refused; recovery handlers must explicitly confirm no conflict.\n- Single-user HTTP Basic authentication; actor and approver identity are bound to authenticated principal.\n\n## Planned architecture and goals
Java-first Spring Boot integration; deterministic and inspectable policy/recovery; separation of action execution, metadata, persistence, and recovery; explicit partial/unknown outcomes; connector-specific semantics; minimal sensitive data capture.

## Logical components
### Core domain
ActionDefinition, ActionRequest, ActionContext, RiskLevel, ReversibilityClass, PolicyDecision, ExecutionOutcome, RecoveryPlan, RecoveryStep, RecoveryOutcome, ActionReceipt, and lifecycle state machine.

### Policy engine
Evaluates configured rules before execution. Initial decisions: ALLOW, DENY, REQUIRE_APPROVAL. For missing contracts, unknown risk, missing mandatory capture, or unknown reversibility, use conservative configurable behavior and fail closed for high-risk operations.

### State capture
Action/connector handler captures minimal before-state or recovery token. Capture is versioned, redacted, access-controlled, and retained per policy. Snapshot availability does not imply safe restoration.

### Execution adapter
Invokes registered action, tracks request/attempt identity, handles timeout without assuming failure, and returns explicit outcome. Never blindly retry non-idempotent operations.

### Recovery planner/executor
Plans only from registered deterministic recovery/compensation handlers. Checks authorization, current state, preconditions, dependencies, idempotency, and conflicts. Prefer preview/dry-run before execution.

### Persistence
PostgreSQL stores lifecycle, policy decisions, snapshot references/metadata, attempts, recovery plans, and audit events. Flyway manages schema. Sensitive payloads may require separate encrypted storage; credentials never belong in action records.

### API and developer integration
Spring Boot starter for configuration and adapter registration; Java core independent of web transport; REST endpoints for action status, approval, recovery preview/execute, and audit retrieval; example application.

### Connectors
Each connector documents permissions, captured state, exact semantics, reversibility, idempotency, rate limits, failure modes, conflict checks, and verification.

## Proposed lifecycle
Action: CREATED → POLICY_CHECKED → APPROVAL_PENDING (optional) → CAPTURED → EXECUTING → SUCCEEDED / FAILED / PARTIAL / UNKNOWN_OUTCOME.

Recovery: RECOVERY_REQUESTED → PLAN_READY → PRECONDITION_CHECKED → RECOVERY_EXECUTING → RECOVERED / COMPENSATED / RECOVERY_FAILED / CONFLICT / MANUAL_ACTION_REQUIRED.

Transitions are validated and persisted. Do not use a generic “rolled back” status for distinct recovery semantics.

## Failure cases
- Remote action succeeds but client times out: UNKNOWN_OUTCOME; reconcile before retry.
- Capture succeeds but action fails: retain/expire capture by policy and record failure.
- Action partially applies: connector-specific reconciliation; do not assume atomicity.
- Newer changes exist: detect conflict and refuse blind restoration.
- Recovery fails: persist attempt and expose remaining/manual steps.
- Duplicate request: durable idempotency and deduplication.
- Connector/agent compromised: policy boundary, scoped credentials, approval, audit.
- Snapshot contains sensitive data: redaction, encryption, retention, restricted access.

## Security boundaries
Treat agent input, tool output, connector response, and external content as untrusted. Agent text cannot grant permissions or override policy. Recovery handlers are trusted registered code/config, not arbitrary LLM scripts. Scope credentials; separate read/write/recovery permissions where possible. Never log tokens. Require authorization for risky recovery. Audit actor, target, policy, and outcome.

## Initial deployment proposal
Spring Boot demo + PostgreSQL + Flyway + Docker Compose. Core SDK should not depend on dashboard or hosted service. Multi-tenancy, production key management, and retention need review before hosted launch.