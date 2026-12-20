package ai.revert.core;

import ai.revert.core.model.*;
import ai.revert.core.spi.*;
import ai.revert.policy.ConservativePolicyEngine;
import org.junit.jupiter.api.Test;
import java.util.Map;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class ActionExecutionServiceTest {
    @Test void requiredSnapshotIsCapturedBeforeExecution() {
        ActionRegistry registry = new ActionRegistry();
        var definition = new ActionDefinition("demo.update", "1", "demo mutation", RiskLevel.LOW, Reversibility.REVERSIBLE, true, false);
        var handler = new ActionHandler() {
            public String actionDefinitionId() { return "demo.update"; }
            public Object captureBeforeState(ActionRequest request) { return "old-value"; }
            public ExecutionOutcome execute(ActionRequest request) { return new ExecutionOutcome(ActionStatus.SUCCEEDED, "ok", Map.of(), null); }
        };
        registry.register(definition, handler, null);
        var service = new ActionExecutionService(registry, new ConservativePolicyEngine());
        var request = new ActionRequest(UUID.randomUUID(), "demo.update", "test", "demo-target", "key-1", Map.of());
        assertEquals(ActionStatus.SUCCEEDED, service.execute(request).status());
        assertEquals("old-value", service.capturedState(request.requestId()));
    }

    @Test void unknownRiskRequiresApprovalAndDoesNotExecute() {
        ActionRegistry registry = new ActionRegistry();
        var definition = new ActionDefinition("demo.unknown", "1", "unknown action", RiskLevel.UNKNOWN, Reversibility.UNKNOWN, false, false);
        var handler = new ActionHandler() {
            public String actionDefinitionId() { return "demo.unknown"; }
            public Object captureBeforeState(ActionRequest request) { return null; }
            public ExecutionOutcome execute(ActionRequest request) { fail("must not execute without approval"); return null; }
        };
        registry.register(definition, handler, null);
        var service = new ActionExecutionService(registry, new ConservativePolicyEngine());
        var request = new ActionRequest(UUID.randomUUID(), "demo.unknown", "test", "target", "key-2", Map.of());
        assertEquals(ActionStatus.FAILED, service.execute(request).status());
        assertTrue(service.execute(request).message().contains("Approval required"));
    }
}
