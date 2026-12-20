package ai.revert.core.spi;

import ai.revert.core.model.ActionRequest;
import ai.revert.core.model.ExecutionOutcome;

/** Connector-owned execution contract. Implementations must document idempotency and timeout semantics. */
public interface ActionHandler {
    String actionDefinitionId();
    Object captureBeforeState(ActionRequest request);
    ExecutionOutcome execute(ActionRequest request);
}
