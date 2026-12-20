package ai.revert.core;

import ai.revert.core.model.*;
import ai.revert.core.spi.*;
import ai.revert.policy.ConservativePolicyEngine;
import org.junit.jupiter.api.Test;
import java.util.Map;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class RecoveryServiceTest {
    @Test void recoveryRunsOnlyAfterSuccessWithRegisteredHandlerAndSnapshot() {
        ActionRegistry registry = new ActionRegistry();
        var definition = new ActionDefinition("demo.restore", "1", "reversible demo", RiskLevel.LOW, Reversibility.REVERSIBLE, true, false);
        registry.register(definition, new ActionHandler() {
            public String actionDefinitionId() { return "demo.restore"; }
            public Object captureBeforeState(ActionRequest request) { return Map.of("value", "before"); }
            public ExecutionOutcome execute(ActionRequest request) { return new ExecutionOutcome(ActionStatus.SUCCEEDED, "done", Map.of(), null); }
        }, new RecoveryHandler() {
            public String actionDefinitionId() { return "demo.restore"; }
            public ConflictCheck verifyNoConflict(ActionRequest request, Object state) { return new ConflictCheck(true, "current state matches expected post-action state"); }
            public RecoveryResult recover(ActionRequest request, Object state) {
                assertEquals(Map.of("value", "before"), state);
                return new RecoveryResult(true, true, "restored");
            }
        });
        var executions = new ActionExecutionService(registry, new ConservativePolicyEngine());
        var request = new ActionRequest(UUID.randomUUID(), "demo.restore", "test", "target", "recover-key", Map.of());
        assertEquals(ActionStatus.SUCCEEDED, executions.execute(request).status());
        var recovery = new RecoveryService(registry, executions).recover(request);
        assertTrue(recovery.completed());
        assertTrue(recovery.exactRestore());
    }

    @Test void unknownReversibilityIsNeverAutomaticallyRecovered() {
        ActionRegistry registry = new ActionRegistry();
        var definition = new ActionDefinition("demo.unsafe", "1", "unknown demo", RiskLevel.UNKNOWN, Reversibility.UNKNOWN, false, false);
        registry.register(definition, new ActionHandler() {
            public String actionDefinitionId() { return "demo.unsafe"; }
            public Object captureBeforeState(ActionRequest request) { return null; }
            public ExecutionOutcome execute(ActionRequest request) { return new ExecutionOutcome(ActionStatus.SUCCEEDED, "done", Map.of(), null); }
        }, new RecoveryHandler() {
            public String actionDefinitionId() { return "demo.unsafe"; }
            public RecoveryResult recover(ActionRequest request, Object state) { fail("must not auto recover unknown action"); return null; }
        });
        var executions = new ActionExecutionService(registry, new ConservativePolicyEngine());
        var request = new ActionRequest(UUID.randomUUID(), "demo.unsafe", "test", "target", "unsafe-key", Map.of());
        executions.execute(request);
        assertFalse(new RecoveryService(registry, executions).recover(request).completed());
    }
}
