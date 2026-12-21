package ai.revert.core;

import ai.revert.core.model.ActionStatus;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ActionLifecycleTest {
    @Test
    void permitsNormalGuardedExecutionAndApprovalResumeTransitions() {
        assertTrue(ActionLifecycle.canTransition(ActionStatus.CREATED, ActionStatus.POLICY_CHECKED));
        assertTrue(ActionLifecycle.canTransition(ActionStatus.POLICY_CHECKED, ActionStatus.CAPTURED));
        assertTrue(ActionLifecycle.canTransition(ActionStatus.CAPTURED, ActionStatus.EXECUTING));
        assertTrue(ActionLifecycle.canTransition(ActionStatus.EXECUTING, ActionStatus.SUCCEEDED));
        assertTrue(ActionLifecycle.canTransition(ActionStatus.APPROVAL_PENDING, ActionStatus.POLICY_CHECKED));
        assertTrue(ActionLifecycle.canTransition(ActionStatus.EXECUTING, ActionStatus.UNKNOWN_OUTCOME));
    }

    @Test
    void terminalActionCannotBeReopenedOrChangedToAnotherTerminalOutcome() {
        assertFalse(ActionLifecycle.canTransition(ActionStatus.SUCCEEDED, ActionStatus.EXECUTING));
        assertFalse(ActionLifecycle.canTransition(ActionStatus.SUCCEEDED, ActionStatus.FAILED));
        assertFalse(ActionLifecycle.canTransition(ActionStatus.UNKNOWN_OUTCOME, ActionStatus.SUCCEEDED));
        assertFalse(ActionLifecycle.canTransition(null, ActionStatus.EXECUTING));
        assertThrows(IllegalStateException.class,
                () -> ActionLifecycle.requireTransition(ActionStatus.SUCCEEDED, ActionStatus.EXECUTING));
    }
}