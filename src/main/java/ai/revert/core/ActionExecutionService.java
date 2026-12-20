package ai.revert.core;

import ai.revert.core.model.*;
import ai.revert.core.spi.ActionHandler;
import ai.revert.core.spi.PolicyEngine;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Minimal guarded execution flow. Durable persistence and approval workflow are not yet wired. */
public class ActionExecutionService {
    private final ActionRegistry registry;
    private final PolicyEngine policy;
    private final Map<String, Object> capturedStates = new ConcurrentHashMap<>();
    private final Map<UUID, ExecutionOutcome> outcomes = new ConcurrentHashMap<>();
    private final Map<String, ExecutionOutcome> idempotencyResults = new ConcurrentHashMap<>();

    public ActionExecutionService(ActionRegistry registry, PolicyEngine policy) {
        this.registry = registry;
        this.policy = policy;
    }

    public synchronized ExecutionOutcome execute(ActionRequest request) {
        ActionDefinition definition = registry.definition(request.actionDefinitionId());
        if (definition == null) throw new IllegalArgumentException("Unregistered action: " + request.actionDefinitionId());
        String scope = definition.id() + ":" + request.idempotencyKey();
        ExecutionOutcome prior = idempotencyResults.get(scope);
        if (prior != null) return prior;
        prior = outcomes.get(request.requestId());
        if (prior != null) return prior;

        PolicyEngine.PolicyResult decision = policy.evaluate(definition, request);
        if (decision.decision() == PolicyDecision.DENY)
            return save(request.requestId(), scope, new ExecutionOutcome(ActionStatus.FAILED, "Policy denied: " + decision.reason(), Map.of(), null));
        if (decision.decision() == PolicyDecision.REQUIRE_APPROVAL)
            return save(request.requestId(), scope, new ExecutionOutcome(ActionStatus.FAILED, "Approval required; approval workflow is not yet implemented", Map.of(), null));

        ActionHandler handler = registry.handler(definition.id());
        if (definition.beforeStateRequired()) {
            Object snapshot = handler.captureBeforeState(request);
            if (snapshot == null) return save(request.requestId(), scope, new ExecutionOutcome(ActionStatus.FAILED, "Required before-state capture returned null; action not executed", Map.of(), null));
            capturedStates.put(request.requestId().toString(), snapshot);
        }
        try {
            ExecutionOutcome result = handler.execute(request);
            return save(request.requestId(), scope, result);
        } catch (RuntimeException exception) {
            return save(request.requestId(), scope, new ExecutionOutcome(ActionStatus.UNKNOWN_OUTCOME,
                    "Handler threw; external effect may have occurred. Reconcile before retry. " + exception.getClass().getSimpleName(), Map.of(), null));
        }
    }

    private ExecutionOutcome save(UUID id, String scope, ExecutionOutcome outcome) {
        outcomes.putIfAbsent(id, outcome);
        idempotencyResults.putIfAbsent(scope, outcomes.get(id));
        return outcomes.get(id);
    }

    public Object capturedState(UUID requestId) { return capturedStates.get(requestId.toString()); }
}
