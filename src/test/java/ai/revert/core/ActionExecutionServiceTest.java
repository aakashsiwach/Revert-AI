package ai.revert.core;

import ai.revert.core.model.*;
import ai.revert.core.spi.*;
import ai.revert.policy.ConservativePolicyEngine;
import org.junit.jupiter.api.Test;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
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

    @Test void missingRequiredSnapshotStopsMutation() {
        ActionRegistry registry = new ActionRegistry();
        var definition = new ActionDefinition("demo.snapshot", "1", "snapshot-required action", RiskLevel.LOW, Reversibility.REVERSIBLE, true, false);
        var handler = new ActionHandler() {
            public String actionDefinitionId() { return "demo.snapshot"; }
            public Object captureBeforeState(ActionRequest request) { return null; }
            public ExecutionOutcome execute(ActionRequest request) { fail("must not execute without snapshot"); return null; }
        };
        registry.register(definition, handler, null);
        var service = new ActionExecutionService(registry, new ConservativePolicyEngine());
        var request = new ActionRequest(UUID.randomUUID(), "demo.snapshot", "test", "target", "snapshot-key", Map.of());
        assertTrue(service.execute(request).message().contains("before-state capture returned null"));
    }

    @Test void repeatedIdempotencyKeyExecutesOnlyOnce() {
        ActionRegistry registry = new ActionRegistry();
        var definition = new ActionDefinition("demo.once", "1", "single mutation", RiskLevel.LOW, Reversibility.REVERSIBLE, false, false);
        var calls = new AtomicInteger();
        var handler = new ActionHandler() {
            public String actionDefinitionId() { return "demo.once"; }
            public Object captureBeforeState(ActionRequest request) { return null; }
            public ExecutionOutcome execute(ActionRequest request) {
                calls.incrementAndGet();
                return new ExecutionOutcome(ActionStatus.SUCCEEDED, "ok", Map.of(), null);
            }
        };
        registry.register(definition, handler, null);
        var service = new ActionExecutionService(registry, new ConservativePolicyEngine());
        var first = new ActionRequest(UUID.randomUUID(), "demo.once", "test", "target", "same-key", Map.of());
        var second = new ActionRequest(UUID.randomUUID(), "demo.once", "test", "target", "same-key", Map.of());
        service.execute(first);
        service.execute(second);
        assertEquals(1, calls.get());
    }
    @Test void handlerExceptionProducesUnknownOutcomeAndIsNotBlindlyRetried() {
        ActionRegistry registry = new ActionRegistry();
        var definition = new ActionDefinition("demo.timeout", "1", "possibly timed out mutation", RiskLevel.LOW,
                Reversibility.REVERSIBLE, false, false);
        var calls = new AtomicInteger();
        registry.register(definition, new ActionHandler() {
            public String actionDefinitionId() { return "demo.timeout"; }
            public Object captureBeforeState(ActionRequest request) { return null; }
            public ExecutionOutcome execute(ActionRequest request) {
                calls.incrementAndGet();
                throw new IllegalStateException("remote timed out after request was sent");
            }
        }, null);
        var service = new ActionExecutionService(registry, new ConservativePolicyEngine());
        var request = new ActionRequest(UUID.randomUUID(), "demo.timeout", "test", "target", "timeout-key", Map.of());

        var first = service.execute(request);
        var second = service.execute(request);

        assertEquals(ActionStatus.UNKNOWN_OUTCOME, first.status());
        assertTrue(first.message().contains("external effect may have occurred"));
        assertEquals(ActionStatus.UNKNOWN_OUTCOME, second.status());
        assertEquals(1, calls.get(), "unknown external outcome must not be blindly retried");
    }

    @Test void inMemoryIdempotencyRejectsChangedPayloadInsteadOfReturningOldResult() {
        ActionRegistry registry = new ActionRegistry();
        var definition = new ActionDefinition("demo.fingerprint", "1", "fingerprint action", RiskLevel.LOW,
                Reversibility.REVERSIBLE, false, false);
        registry.register(definition, new ActionHandler() {
            public String actionDefinitionId() { return "demo.fingerprint"; }
            public Object captureBeforeState(ActionRequest request) { return null; }
            public ExecutionOutcome execute(ActionRequest request) {
                return new ExecutionOutcome(ActionStatus.SUCCEEDED, "ok", Map.of(), null);
            }
        }, null);
        var service = new ActionExecutionService(registry, new ConservativePolicyEngine());
        var original = new ActionRequest(UUID.randomUUID(), definition.id(), "actor", "target", "same-key", Map.of("value", "one"));
        var altered = new ActionRequest(UUID.randomUUID(), definition.id(), "actor", "target", "same-key", Map.of("value", "two"));

        assertEquals(ActionStatus.SUCCEEDED, service.execute(original).status());
        assertThrows(IllegalStateException.class, () -> service.execute(altered));
    }

}
