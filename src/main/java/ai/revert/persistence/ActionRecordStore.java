package ai.revert.persistence;

import ai.revert.core.model.*;
import java.time.Instant;
import java.util.UUID;

/** Durable action lifecycle storage contract. Payloads and captured secrets must not be persisted by default. */
public interface ActionRecordStore {
    RecordCreation create(ActionRequest request, ActionDefinition definition);
    void recordPolicy(UUID requestId, PolicyDecision decision, String reason, ActionStatus status);
    void markExecuting(UUID requestId);
    ActionStatus status(UUID requestId);
    ActionRecordView findForActor(UUID recordId, String actor);
    boolean requestMatches(UUID recordId, ActionRequest request);
    java.util.List<AuditEventView> auditForActor(UUID recordId, String actor);
    record RecordCreation(UUID id, boolean created) {}
    record ActionRecordView(UUID id, String actionDefinitionId, String actor, String target,
                            ActionStatus status, String riskLevel, String reversibility, Instant createdAt, String outcomeMessage) {}
    record AuditEventView(long id, String eventType, String actor, String detailJson, Instant occurredAt) {}
    void recordBeforeStateReference(UUID requestId, String reference);
    void recordOutcome(UUID requestId, ExecutionOutcome outcome);
    ExecutionOutcome outcome(UUID requestId);
    RecoveryOutcome recoveryOutcome(UUID recordId);
    RecoveryOutcome recoveryOutcomeForKey(UUID recordId, String idempotencyKey);
    void recordRecoveryOutcome(UUID recordId, RecoveryOutcome outcome);
    void recordRecoveryResult(UUID recordId, RecoveryOutcome outcome);
    void recordRecoveryResult(UUID recordId, RecoveryOutcome outcome, String idempotencyKey);
    void recordRecoveryAttempt(UUID recordId, RecoveryOutcome outcome);
    boolean claimRecovery(UUID recordId, UUID lockToken, java.time.Duration lease);\n    boolean renewRecovery(UUID recordId, UUID lockToken, java.time.Duration lease);
    boolean claimExecution(UUID recordId, UUID lockToken, java.time.Duration lease);
    void releaseExecution(UUID recordId, UUID lockToken);
    void releaseRecovery(UUID recordId, UUID lockToken);
    java.util.List<RecoveryAttemptView> recoveryAttemptsForActor(UUID recordId, String actor);
    record RecoveryAttemptView(long id, boolean completed, boolean exactRestore, boolean verified, String message, Instant recordedAt) {}
    record RecoveryOutcome(boolean completed, boolean exactRestore, boolean verified, String message, Instant recordedAt) {
        public RecoveryOutcome(boolean completed, boolean exactRestore, String message, Instant recordedAt) {
            this(completed, exactRestore, false, message, recordedAt);
        }
    }
    void appendAudit(UUID requestId, String eventType, String actor, String detailJson);
}