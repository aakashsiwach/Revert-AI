package ai.revert.core;

import ai.revert.core.model.ActionStatus;
import java.util.EnumSet;
import java.util.Map;

/** Explicit allowed transitions for the durable action lifecycle; terminal states cannot be reopened. */
public final class ActionLifecycle {
    private static final Map<ActionStatus, EnumSet<ActionStatus>> TRANSITIONS = Map.of(
            ActionStatus.CREATED, EnumSet.of(ActionStatus.POLICY_CHECKED, ActionStatus.APPROVAL_PENDING, ActionStatus.FAILED),
            ActionStatus.POLICY_CHECKED, EnumSet.of(ActionStatus.CAPTURED, ActionStatus.EXECUTING, ActionStatus.APPROVAL_PENDING, ActionStatus.FAILED),
            ActionStatus.CAPTURED, EnumSet.of(ActionStatus.POLICY_CHECKED, ActionStatus.EXECUTING, ActionStatus.FAILED),
            ActionStatus.APPROVAL_PENDING, EnumSet.of(ActionStatus.POLICY_CHECKED, ActionStatus.FAILED),
            ActionStatus.EXECUTING, EnumSet.of(ActionStatus.SUCCEEDED, ActionStatus.FAILED, ActionStatus.PARTIAL, ActionStatus.UNKNOWN_OUTCOME),
            ActionStatus.SUCCEEDED, EnumSet.noneOf(ActionStatus.class),
            ActionStatus.FAILED, EnumSet.noneOf(ActionStatus.class),
            ActionStatus.PARTIAL, EnumSet.noneOf(ActionStatus.class),
            ActionStatus.UNKNOWN_OUTCOME, EnumSet.noneOf(ActionStatus.class));

    private ActionLifecycle() {}

    public static boolean canTransition(ActionStatus current, ActionStatus next) {
        if (current == null || next == null) return false;
        if (current == next) return current == ActionStatus.FAILED;
        return TRANSITIONS.getOrDefault(current, EnumSet.noneOf(ActionStatus.class)).contains(next);
    }

    public static void requireTransition(ActionStatus current, ActionStatus next) {
        if (!canTransition(current, next))
            throw new IllegalStateException("Invalid action lifecycle transition: " + current + " -> " + next);
    }
}