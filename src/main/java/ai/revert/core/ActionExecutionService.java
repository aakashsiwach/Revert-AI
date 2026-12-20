package ai.revert.core;

import ai.revert.core.model.*;
import ai.revert.core.spi.ActionHandler;
import ai.revert.core.spi.PolicyEngine;
import ai.revert.persistence.ActionRecordStore;
import ai.revert.persistence.BeforeStateStore;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Guarded execution flow with durable action, audit, and encrypted snapshot storage. Approval-to-execution resume is not yet wired. */
public class ActionExecutionService {
    private final ActionRegistry registry;
    private final PolicyEngine policy;
    private final ActionRecordStore recordStore;
    private final BeforeStateStore beforeStateStore;
    private final Map<UUID, String> snapshotReferences = new ConcurrentHashMap<>();
    private final Map<UUID, UUID> recordIds = new ConcurrentHashMap<>();
    private final Map<UUID, Object> capturedStates = new ConcurrentHashMap<>();
    private final Map<UUID, ExecutionOutcome> outcomes = new ConcurrentHashMap<>();
    private final Map<String, ExecutionOutcome> idempotencyResults = new ConcurrentHashMap<>();

    public ActionExecutionService(ActionRegistry registry, PolicyEngine policy) {
        this(registry, policy, null, null);
    }

    public ActionExecutionService(ActionRegistry registry, PolicyEngine policy, ActionRecordStore recordStore) {
        this(registry, policy, recordStore, null);
    }

    public ActionExecutionService(ActionRegistry registry, PolicyEngine policy, ActionRecordStore recordStore, BeforeStateStore beforeStateStore) {
        this.registry = registry;
        this.policy = policy;
        this.recordStore = recordStore;
        this.beforeStateStore = beforeStateStore;
    }

    public synchronized ExecutionOutcome execute(ActionRequest request) {
        ActionDefinition definition = registry.definition(request.actionDefinitionId());
        if (definition == null) throw new IllegalArgumentException("Unregistered action: " + request.actionDefinitionId());
        String scope = definition.id() + ":" + request.idempotencyKey();
        ExecutionOutcome prior = idempotencyResults.get(scope);
        if (prior != null) return prior;
        prior = outcomes.get(request.requestId());
        if (prior != null) return prior;
        UUID recordId = request.requestId();
        if (recordStore != null) recordId = recordStore.create(request, definition);
        recordIds.put(request.requestId(), recordId);

        PolicyEngine.PolicyResult decision = policy.evaluate(definition, request);
        if (recordStore != null) recordStore.recordPolicy(recordId, decision.decision(), decision.reason(), decision.decision() == PolicyDecision.ALLOW ? ActionStatus.POLICY_CHECKED : ActionStatus.FAILED);
        if (decision.decision() == PolicyDecision.DENY)
            return persistAndSave(recordId, request.requestId(), scope, new ExecutionOutcome(ActionStatus.FAILED, "Policy denied: " + decision.reason(), Map.of(), null));
        if (decision.decision() == PolicyDecision.REQUIRE_APPROVAL)
            return persistAndSave(recordId, request.requestId(), scope, new ExecutionOutcome(ActionStatus.FAILED, "Approval required; approval workflow is not yet implemented", Map.of(), null));

        ActionHandler handler = registry.handler(definition.id());
        if (definition.beforeStateRequired()) {
            try {
                Object snapshot = handler.captureBeforeState(request);
                if (snapshot == null) return persistAndSave(recordId, request.requestId(), scope, new ExecutionOutcome(ActionStatus.FAILED, "Required before-state capture returned null; action not executed", Map.of(), null));
                capturedStates.put(request.requestId(), snapshot);
                if (beforeStateStore != null) {
                    String reference = beforeStateStore.save(recordId, snapshot);
                    snapshotReferences.put(request.requestId(), reference);
                    if (recordStore != null) recordStore.recordBeforeStateReference(recordId, reference);
                }
            } catch (RuntimeException exception) {
                return persistAndSave(recordId, request.requestId(), scope, new ExecutionOutcome(ActionStatus.FAILED,
                        "Before-state capture/storage failed; action not executed. " + exception.getClass().getSimpleName(), Map.of(), null));
            }
        }
        try {
            ExecutionOutcome result = handler.execute(request);
            return persistAndSave(recordId, request.requestId(), scope, result);
        } catch (RuntimeException exception) {
            return persistAndSave(recordId, request.requestId(), scope, new ExecutionOutcome(ActionStatus.UNKNOWN_OUTCOME,
                    "Handler threw; external effect may have occurred. Reconcile before retry. " + exception.getClass().getSimpleName(), Map.of(), null));
        }
    }

    private ExecutionOutcome persistAndSave(UUID recordId, UUID requestId, String scope, ExecutionOutcome outcome) {
        if (recordStore != null) recordStore.recordOutcome(recordId, outcome);
        return save(requestId, scope, outcome);
    }

    private ExecutionOutcome save(UUID id, String scope, ExecutionOutcome outcome) {
        outcomes.putIfAbsent(id, outcome);
        idempotencyResults.putIfAbsent(scope, outcomes.get(id));
        return outcomes.get(id);
    }

    public Object capturedState(UUID requestId) {
        Object inMemory = capturedStates.get(requestId);
        if (inMemory != null) return inMemory;
        String reference = snapshotReferences.get(requestId);
        return reference != null && beforeStateStore != null ? beforeStateStore.load(reference) : null;
    }
    public ExecutionOutcome outcome(UUID requestId) { return outcomes.get(requestId); }
    public UUID recordId(UUID requestId) { return recordIds.getOrDefault(requestId, requestId); }
}
