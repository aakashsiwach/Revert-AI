package ai.revert.core.spi;

import ai.revert.core.model.ActionRequest;

/** Deterministic registered recovery code; never generated as executable code by an LLM. */
public interface RecoveryHandler {
    String actionDefinitionId();

    /** Read-only check against the recorded intended post-action state; fail closed by default. */
    default ConflictCheck verifyNoConflict(ActionRequest originalRequest, Object capturedState) {
        return new ConflictCheck(false, "Recovery handler has no conflict check; automatic recovery refused");
    }

    RecoveryResult recover(ActionRequest originalRequest, Object capturedState);

    /** Verify the target after recovery; default explicitly reports unverified state. */
    default Verification verifyRecoveredState(ActionRequest originalRequest, Object capturedState, RecoveryResult result) {
        return new Verification(false, "Connector does not implement post-recovery verification");
    }

    record ConflictCheck(boolean safeToRecover, String message) {}
    record RecoveryResult(boolean completed, boolean exactRestore, String message) {}
    record Verification(boolean verified, String message) {}
}