package ai.revert.core;

import ai.revert.core.model.*;
import ai.revert.core.spi.RecoveryHandler;
import ai.revert.persistence.ActionRecordStore;
import ai.revert.persistence.BeforeStateStore;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;\nimport java.util.concurrent.Executors;\nimport java.util.concurrent.ScheduledExecutorService;\nimport java.util.concurrent.ScheduledFuture;\nimport java.util.concurrent.TimeUnit;\nimport java.util.concurrent.atomic.AtomicBoolean;

/** Calls only trusted, registered recovery code; does not generate compensation code from model output. */
public class RecoveryService {
    private final ActionRegistry registry;
    private final ActionExecutionService executions;
    private final ActionRecordStore recordStore;
    private final BeforeStateStore beforeStateStore;
    private final Map<UUID, RecoveryOutcome> recoveryOutcomes = new ConcurrentHashMap<>();
    private final ScheduledExecutorService leaseRenewalExecutor = Executors.newSingleThreadScheduledExecutor(task -> {
        Thread thread = new Thread(task, "revert-ai-recovery-lease-renewal");
        thread.setDaemon(true);
        return thread;
    });

    public RecoveryService(ActionRegistry registry, ActionExecutionService executions) { this(registry, executions, null, null); }
    public RecoveryService(ActionRegistry registry, ActionExecutionService executions, ActionRecordStore recordStore) { this(registry, executions, recordStore, null); }
    public RecoveryService(ActionRegistry registry, ActionExecutionService executions, ActionRecordStore recordStore, BeforeStateStore beforeStateStore) {
        this.registry = registry; this.executions = executions; this.recordStore = recordStore; this.beforeStateStore = beforeStateStore;
    }

    /** Read-only eligibility/conflict check; never executes a recovery handler or persists a result. */
    public synchronized RecoveryPlan preview(ActionRequest request) {
        ActionDefinition definition = registry.definition(request.actionDefinitionId());
        if (definition == null) return blocked(request, "Action is not registered", Reversibility.UNKNOWN);
        UUID recordId = executions.recordId(request.requestId());
        if (recordStore != null) {
            ActionRecordStore.ActionRecordView receipt = recordStore.findForActor(recordId, request.actor());
            if (receipt == null) return blocked(request, "Original action is missing or is not owned by the authenticated actor", definition.reversibility());
            if (!receipt.actionDefinitionId().equals(request.actionDefinitionId()) || !receipt.target().equals(request.target()))
                return blocked(request, "Recovery request does not match the original action receipt", definition.reversibility());
            if (!recordStore.requestMatches(recordId, request))
                return blocked(request, "Recovery request payload does not match the original action fingerprint", definition.reversibility());
        }
        if (definition.reversibility() == Reversibility.IRREVERSIBLE || definition.reversibility() == Reversibility.UNKNOWN)
            return blocked(request, "Action is classified as non-reversible or unknown", definition.reversibility());
        ExecutionOutcome execution = executions.outcome(request.requestId());
        if (execution == null && recordStore != null) execution = recordStore.outcome(recordId);
        if (execution == null || (execution.status() != ActionStatus.SUCCEEDED && execution.status() != ActionStatus.PARTIAL))
            return blocked(request, "Recovery requires a known successful or partial original outcome", definition.reversibility());
        RecoveryHandler handler = registry.recoveryHandler(definition.id());
        if (handler == null) return blocked(request, "No trusted recovery handler registered", definition.reversibility());
        Object snapshot = snapshot(request.requestId(), recordId);
        if (definition.beforeStateRequired() && snapshot == null) return blocked(request, "Required before-state is unavailable", definition.reversibility());
        try {
            RecoveryHandler.ConflictCheck conflict = handler.verifyNoConflict(request, snapshot);
            return new RecoveryPlan(request.requestId(), definition.id(), request.target(), definition.reversibility(),
                    execution.status(), snapshot != null, conflict.safeToRecover(), conflict.safeToRecover(),
                    conflict.safeToRecover() ? "Recovery preconditions passed: " + conflict.message()
                            : "Conflict check blocked recovery: " + conflict.message());
        } catch (RuntimeException exception) {
            return blocked(request, "Recovery preview failed safely: " + exception.getClass().getSimpleName(), definition.reversibility());
        }
    }

    public synchronized RecoveryOutcome recover(ActionRequest request) {
        return recover(request, null);
    }

    public synchronized RecoveryOutcome recover(ActionRequest request, String idempotencyKey) {
        UUID recordId = executions.recordId(request.requestId());
        // Validate authorization before any outcome/cache/audit writes; a rejected caller
        // must not be able to poison the owner's durable recovery status.
        if (recordStore != null) {
            ActionRecordStore.ActionRecordView receipt = recordStore.findForActor(recordId, request.actor());
            if (receipt == null) return denied("Original action is missing or is not owned by the authenticated actor");
            if (!receipt.actionDefinitionId().equals(request.actionDefinitionId()) || !receipt.target().equals(request.target()))
                return denied("Recovery request does not match the original action receipt");
            if (!recordStore.requestMatches(recordId, request))
                return denied("Recovery request payload does not match the original action fingerprint");
        }
        ActionDefinition definition = registry.definition(request.actionDefinitionId());
        if (definition == null) return denied("Action is not registered");

        if (idempotencyKey != null && !idempotencyKey.matches("[A-Za-z0-9._:-]{1,128}"))
            return denied("Recovery idempotency key must be 1-128 safe characters");
        if (recordStore != null && idempotencyKey != null) {
            ActionRecordStore.RecoveryOutcome keyed = recordStore.recoveryOutcomeForKey(recordId, idempotencyKey);
            if (keyed != null) return new RecoveryOutcome(keyed.completed(), keyed.exactRestore(), keyed.verified(), keyed.message());
        }
        RecoveryOutcome prior = recoveryOutcomes.get(request.requestId());
        if (prior != null && prior.completed()) return prior;
        if (recordStore != null) {
            ActionRecordStore.RecoveryOutcome persisted = recordStore.recoveryOutcome(recordId);
            if (persisted != null && persisted.completed()) {
                RecoveryOutcome restored = new RecoveryOutcome(persisted.completed(), persisted.exactRestore(), persisted.verified(), persisted.message());
                recoveryOutcomes.put(request.requestId(), restored);
                return restored;
            }
        }
        UUID lockToken = UUID.randomUUID();
        boolean leaseClaimed = false;
        AtomicBoolean leaseLost = new AtomicBoolean(false);
        ScheduledFuture<?> leaseRenewal = null;
        if (recordStore != null) {
            leaseClaimed = recordStore.claimRecovery(recordId, lockToken, java.time.Duration.ofMinutes(30));
            if (!leaseClaimed) return denied("Another recovery attempt is in progress for this action");
            leaseRenewal = leaseRenewalExecutor.scheduleAtFixedRate(() -> {
                try {
                    if (!recordStore.renewRecovery(recordId, lockToken, java.time.Duration.ofMinutes(30))) leaseLost.set(true);
                } catch (RuntimeException exception) {
                    leaseLost.set(true);
                }
            }, 60, 60, TimeUnit.SECONDS);
        }
        try {
            // Failed attempts may be retried only after fresh checks and a cross-process lease.
            RecoveryPlan plan = preview(request);
            if (!plan.eligible()) return save(request.requestId(), new RecoveryOutcome(false, false, false, plan.message()), idempotencyKey);
            RecoveryHandler handler = registry.recoveryHandler(definition.id());
            Object snapshot = snapshot(request.requestId(), recordId);
            try {
                RecoveryHandler.RecoveryResult result = handler.recover(request, snapshot);
                if (leaseLost.get()) return save(request.requestId(), new RecoveryOutcome(false, false, false,
                        "Recovery lease was lost during handler execution; reconcile provider state before retry"), idempotencyKey);
                if (!result.completed()) return save(request.requestId(), new RecoveryOutcome(false, result.exactRestore(), false, result.message()), idempotencyKey);
                RecoveryHandler.Verification verification = handler.verifyRecoveredState(request, snapshot, result);
                if (leaseLost.get()) return save(request.requestId(), new RecoveryOutcome(false, false, false,
                        "Recovery lease was lost during verification; reconcile provider state before retry"), idempotencyKey);
                String message = result.message() + (verification.verified()
                        ? " Post-recovery verification passed: " + verification.message()
                        : " Recovery handler completed, but post-recovery state is not verified: " + verification.message());
                return save(request.requestId(), new RecoveryOutcome(true, result.exactRestore(), verification.verified(), message), idempotencyKey);
            } catch (RuntimeException exception) {
                return save(request.requestId(), new RecoveryOutcome(false, false, false,
                        "Recovery handler threw; inspect target state before retry. " + exception.getClass().getSimpleName()), idempotencyKey);
            }
        } finally {
            if (leaseRenewal != null) leaseRenewal.cancel(false);
            if (leaseClaimed) recordStore.releaseRecovery(recordId, lockToken);
        }
    }

    /** Owner-only durable status lookup. Missing and foreign records intentionally match. */
    public RecoveryOutcome recoveryStatus(UUID recordId, String actor) {
        if (recordStore != null) {
            if (recordStore.findForActor(recordId, actor) == null) return null;
            ActionRecordStore.RecoveryOutcome persisted = recordStore.recoveryOutcome(recordId);
            if (persisted == null) return null;
            return new RecoveryOutcome(persisted.completed(), persisted.exactRestore(), persisted.verified(), persisted.message());
        }
        return recoveryOutcomes.get(recordId);
    }

    /** Returns append-only attempt history only after durable owner validation. */
    public java.util.List<ActionRecordStore.RecoveryAttemptView> recoveryAttempts(UUID recordId, String actor) {
        if (recordStore == null || recordStore.findForActor(recordId, actor) == null) return java.util.List.of();
        return recordStore.recoveryAttemptsForActor(recordId, actor);
    }

    private Object snapshot(UUID requestId, UUID recordId) {
        Object value = executions.capturedState(requestId);
        return value == null && beforeStateStore != null ? beforeStateStore.load(recordId.toString()) : value;
    }
    private RecoveryPlan blocked(ActionRequest request, String message, Reversibility reversibility) {
        return new RecoveryPlan(request.requestId(), request.actionDefinitionId(), request.target(), reversibility,
                null, false, false, false, message);
    }
    private RecoveryOutcome denied(String message) { return new RecoveryOutcome(false, false, false, message); }
    private RecoveryOutcome save(UUID id, RecoveryOutcome outcome) {
        return save(id, outcome, null);
    }

    private RecoveryOutcome save(UUID id, RecoveryOutcome outcome, String idempotencyKey) {
        if (recordStore != null) {
            UUID recordId = executions.recordId(id);
            ActionRecordStore.RecoveryOutcome persisted = new ActionRecordStore.RecoveryOutcome(
                    outcome.completed(), outcome.exactRestore(), outcome.verified(), outcome.message(), java.time.Instant.now());
            if (idempotencyKey == null) recordStore.recordRecoveryResult(recordId, persisted);
            else recordStore.recordRecoveryResult(recordId, persisted, idempotencyKey);
        }
        recoveryOutcomes.put(id, outcome);
        return outcome;
    }

    public record RecoveryPlan(UUID requestId, String actionDefinitionId, String target, Reversibility reversibility,
                               ActionStatus originalStatus, boolean snapshotAvailable, boolean conflictCheckPassed,
                               boolean eligible, String message) {}
    public record RecoveryOutcome(boolean completed, boolean exactRestore, boolean verified, String message) {
        public RecoveryOutcome(boolean completed, boolean exactRestore, String message) { this(completed, exactRestore, false, message); }
    }
}