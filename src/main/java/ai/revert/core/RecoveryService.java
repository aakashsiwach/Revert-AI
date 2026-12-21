package ai.revert.core;

import ai.revert.core.model.*;
import ai.revert.core.spi.RecoveryHandler;
import ai.revert.persistence.ActionRecordStore;
import ai.revert.persistence.BeforeStateStore;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Calls only trusted, registered recovery code; does not generate compensation code from model output. */
public class RecoveryService {
    private final ActionRegistry registry;
    private final ActionExecutionService executions;
    private final ActionRecordStore recordStore;
    private final BeforeStateStore beforeStateStore;
    private final Map<UUID, RecoveryOutcome> recoveryOutcomes = new ConcurrentHashMap<>();

    public RecoveryService(ActionRegistry registry, ActionExecutionService executions) {
        this(registry, executions, null, null);
    }

    public RecoveryService(ActionRegistry registry, ActionExecutionService executions, ActionRecordStore recordStore) {
        this(registry, executions, recordStore, null);
    }

    public RecoveryService(ActionRegistry registry, ActionExecutionService executions, ActionRecordStore recordStore, BeforeStateStore beforeStateStore) {
        this.registry = registry;
        this.executions = executions;
        this.recordStore = recordStore;
        this.beforeStateStore = beforeStateStore;
    }

    public synchronized RecoveryOutcome recover(ActionRequest originalRequest) {
        ActionDefinition definition = registry.definition(originalRequest.actionDefinitionId());
        if (definition == null) return save(originalRequest.requestId(), new RecoveryOutcome(false, false, "Action is not registered"));
        UUID recordId = executions.recordId(originalRequest.requestId());
        if (recordStore != null) {
            // Recovery requests are reconstructed at the API boundary; never trust their
            // actor/action/target without checking the durable original receipt.
            ActionRecordStore.ActionRecordView receipt = recordStore.findForActor(recordId, originalRequest.actor());
            if (receipt == null)
                return save(originalRequest.requestId(), new RecoveryOutcome(false, false, "Original action is missing or is not owned by the authenticated actor"));
            if (!receipt.actionDefinitionId().equals(originalRequest.actionDefinitionId())
                    || !receipt.target().equals(originalRequest.target()))
                return save(originalRequest.requestId(), new RecoveryOutcome(false, false, "Recovery request does not match the original action receipt"));
        }
        RecoveryOutcome prior = recoveryOutcomes.get(originalRequest.requestId());
        if (prior != null) return prior;
        if (recordStore != null) {
            ActionRecordStore.RecoveryOutcome persisted = recordStore.recoveryOutcome(recordId);
            if (persisted != null) {
                RecoveryOutcome restored = new RecoveryOutcome(persisted.completed(), persisted.exactRestore(), persisted.message());
                recoveryOutcomes.put(originalRequest.requestId(), restored);
                return restored;
            }
        }
        if (definition.reversibility() == Reversibility.IRREVERSIBLE || definition.reversibility() == Reversibility.UNKNOWN)
            return save(originalRequest.requestId(), new RecoveryOutcome(false, false, "Action is classified as non-reversible or unknown; no automatic recovery attempted"));
        ExecutionOutcome execution = executions.outcome(originalRequest.requestId());
        if (execution == null && recordStore != null) execution = recordStore.outcome(recordId);
        if (execution == null || (execution.status() != ActionStatus.SUCCEEDED && execution.status() != ActionStatus.PARTIAL))
            return save(originalRequest.requestId(), new RecoveryOutcome(false, false, "Recovery requires a known successful or partial original outcome"));
        RecoveryHandler handler = registry.recoveryHandler(definition.id());
        if (handler == null) return save(originalRequest.requestId(), new RecoveryOutcome(false, false, "No trusted recovery handler registered"));
        Object snapshot = executions.capturedState(originalRequest.requestId());
        if (snapshot == null && beforeStateStore != null) snapshot = beforeStateStore.load(recordId.toString());
        if (definition.beforeStateRequired() && snapshot == null)
            return save(originalRequest.requestId(), new RecoveryOutcome(false, false, "Required before-state is unavailable"));
        try {
            RecoveryHandler.ConflictCheck conflict = handler.verifyNoConflict(originalRequest, snapshot);
            if (!conflict.safeToRecover())
                return save(originalRequest.requestId(), new RecoveryOutcome(false, false, "Conflict check blocked recovery: " + conflict.message()));
            RecoveryHandler.RecoveryResult result = handler.recover(originalRequest, snapshot);
            return save(originalRequest.requestId(), new RecoveryOutcome(result.completed(), result.exactRestore(), result.message()));
        } catch (RuntimeException exception) {
            return save(originalRequest.requestId(), new RecoveryOutcome(false, false,
                    "Recovery handler threw; inspect target state before retry. " + exception.getClass().getSimpleName()));
        }
    }

    /**
     * Returns the saved recovery result only after confirming the authenticated actor
     * owns the original action receipt. Missing and foreign records intentionally match.
     */
    public RecoveryOutcome recoveryStatus(UUID recordId, String actor) {
        if (recordStore != null) {
            if (recordStore.findForActor(recordId, actor) == null) return null;
            ActionRecordStore.RecoveryOutcome persisted = recordStore.recoveryOutcome(recordId);
            if (persisted == null) return null;
            return new RecoveryOutcome(persisted.completed(), persisted.exactRestore(), persisted.message());
        }
        return recoveryOutcomes.get(recordId);
    }

    private RecoveryOutcome save(UUID id, RecoveryOutcome outcome) {
        recoveryOutcomes.putIfAbsent(id, outcome);
        RecoveryOutcome canonical = recoveryOutcomes.get(id);
        if (recordStore != null) {
            UUID recordId = executions.recordId(id);
            recordStore.recordRecoveryOutcome(recordId,
                    new ActionRecordStore.RecoveryOutcome(canonical.completed(), canonical.exactRestore(),
                            canonical.message(), java.time.Instant.now()));
        }
        return canonical;
    }

    public record RecoveryOutcome(boolean completed, boolean exactRestore, String message) {}
}