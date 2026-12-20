package ai.revert.persistence;

import ai.revert.core.model.*;
import java.util.UUID;

/** Durable action lifecycle storage contract. Payloads and captured secrets must not be persisted by default. */
public interface ActionRecordStore {
    UUID create(ActionRequest request, ActionDefinition definition);
    void recordPolicy(UUID requestId, PolicyDecision decision, String reason, ActionStatus status);
    void recordBeforeStateReference(UUID requestId, String reference);
    void recordOutcome(UUID requestId, ExecutionOutcome outcome);
    ExecutionOutcome outcome(UUID requestId);
    void appendAudit(UUID requestId, String eventType, String actor, String detailJson);
}
