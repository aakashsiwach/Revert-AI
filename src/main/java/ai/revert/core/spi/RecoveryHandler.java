package ai.revert.core.spi;

import ai.revert.core.model.ActionRequest;

/** Deterministic registered recovery code; never generated as executable code by an LLM. */
public interface RecoveryHandler {
    String actionDefinitionId();

    /** Must compare current target state to the recorded post-action state to prevent clobbering newer changes. */
    default ConflictCheck verifyNoConflict(ActionRequest originalRequest, Object capturedState) {
        return new ConflictCheck(false, "Recovery handler has no conflict check; automatic recovery refused");
    }

    RecoveryResult recover(ActionRequest originalRequest, Object capturedState);
    record ConflictCheck(boolean safeToRecover, String message) {}
    record RecoveryResult(boolean completed, boolean exactRestore, String message) {}
}
