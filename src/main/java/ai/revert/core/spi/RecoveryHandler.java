package ai.revert.core.spi;

import ai.revert.core.model.ActionRequest;

/** Deterministic registered recovery/compensation handler; never generated as executable code by an LLM. */
public interface RecoveryHandler {
    String actionDefinitionId();
    RecoveryResult recover(ActionRequest originalRequest, Object capturedState);
    record RecoveryResult(boolean completed, boolean exactRestore, String message) {}
}
