package ai.revert.core;

import ai.revert.core.model.*;
import ai.revert.core.spi.*;
import ai.revert.policy.ConservativePolicyEngine;
import org.junit.jupiter.api.Test;
import java.util.Map;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import ai.revert.persistence.ActionRecordStore;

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
    @Test void durableRecoveryRejectsActorWithoutOwnedOriginalReceipt() {
        ActionRegistry registry = new ActionRegistry();
        var definition = new ActionDefinition("demo.owner-check", "1", "owner check", RiskLevel.LOW, Reversibility.REVERSIBLE, false, false);
        registry.register(definition, new ActionHandler() {
            public String actionDefinitionId() { return "demo.owner-check"; }
            public Object captureBeforeState(ActionRequest request) { return null; }
            public ExecutionOutcome execute(ActionRequest request) { return new ExecutionOutcome(ActionStatus.SUCCEEDED, "done", Map.of(), null); }
        }, new RecoveryHandler() {
            public String actionDefinitionId() { return "demo.owner-check"; }
            public RecoveryResult recover(ActionRequest request, Object state) { fail("unauthorized recovery must not execute"); return null; }
        });
        var executions = new ActionExecutionService(registry, new ConservativePolicyEngine());
        var request = new ActionRequest(UUID.randomUUID(), "demo.owner-check", "attacker", "target", "owner-key", Map.of());
        executions.execute(request);
        ActionRecordStore records = mock(ActionRecordStore.class);
        when(records.findForActor(request.requestId(), "attacker")).thenReturn(null);

        var result = new RecoveryService(registry, executions, records).recover(request);

        assertFalse(result.completed());
        assertTrue(result.message().contains("not owned"));
        verify(records).findForActor(request.requestId(), "attacker");
        verify(records, never()).recoveryOutcome(any());
        verify(records, never()).recordRecoveryOutcome(any(), any());
        verify(records, never()).recordRecoveryAttempt(any(), any());
        verify(records, never()).recordRecoveryResult(any(), any());
    }

    @Test void durableRecoveryRejectsMismatchedTargetReceipt() {
        ActionRegistry registry = new ActionRegistry();
        var definition = new ActionDefinition("demo.target-check", "1", "target check", RiskLevel.LOW, Reversibility.REVERSIBLE, false, false);
        registry.register(definition, new ActionHandler() {
            public String actionDefinitionId() { return "demo.target-check"; }
            public Object captureBeforeState(ActionRequest request) { return null; }
            public ExecutionOutcome execute(ActionRequest request) { return new ExecutionOutcome(ActionStatus.SUCCEEDED, "done", Map.of(), null); }
        }, new RecoveryHandler() {
            public String actionDefinitionId() { return "demo.target-check"; }
            public RecoveryResult recover(ActionRequest request, Object state) { fail("mismatched target must not recover"); return null; }
        });
        var executions = new ActionExecutionService(registry, new ConservativePolicyEngine());
        var original = new ActionRequest(UUID.randomUUID(), "demo.target-check", "owner", "original-target", "target-key", Map.of());
        executions.execute(original);
        ActionRecordStore records = mock(ActionRecordStore.class);
        when(records.findForActor(original.requestId(), "owner")).thenReturn(
                new ActionRecordStore.ActionRecordView(original.requestId(), definition.id(), "owner", "original-target",
                        ActionStatus.SUCCEEDED, "LOW", "REVERSIBLE", java.time.Instant.now(), "done"));
        var forged = new ActionRequest(original.requestId(), definition.id(), "owner", "different-target", "target-key", Map.of());

        var result = new RecoveryService(registry, executions, records).recover(forged);

        assertFalse(result.completed());
        assertTrue(result.message().contains("does not match"));
    }

    @Test void durableRecoveryRejectsPayloadChangedAfterOriginalExecution() {
        ActionRegistry registry = new ActionRegistry();
        var definition = new ActionDefinition("demo.payload-check", "1", "payload check", RiskLevel.LOW, Reversibility.REVERSIBLE, false, false);
        registry.register(definition, new ActionHandler() {
            public String actionDefinitionId() { return "demo.payload-check"; }
            public Object captureBeforeState(ActionRequest request) { return null; }
            public ExecutionOutcome execute(ActionRequest request) { return new ExecutionOutcome(ActionStatus.SUCCEEDED, "done", Map.of(), null); }
        }, new RecoveryHandler() {
            public String actionDefinitionId() { return "demo.payload-check"; }
            public RecoveryResult recover(ActionRequest request, Object state) { fail("forged payload must not reach recovery handler"); return null; }
        });
        var executions = new ActionExecutionService(registry, new ConservativePolicyEngine());
        var original = new ActionRequest(UUID.randomUUID(), "demo.payload-check", "owner", "same-target", "payload-key", Map.of("resourceId", "original"));
        executions.execute(original);
        ActionRecordStore records = mock(ActionRecordStore.class);
        when(records.findForActor(original.requestId(), "owner")).thenReturn(
                new ActionRecordStore.ActionRecordView(original.requestId(), definition.id(), "owner", "same-target",
                        ActionStatus.SUCCEEDED, "LOW", "REVERSIBLE", java.time.Instant.now(), "done"));
        when(records.requestMatches(original.requestId(), original)).thenReturn(true);
        var forged = new ActionRequest(original.requestId(), definition.id(), "owner", "same-target", "payload-key", Map.of("resourceId", "attacker-controlled"));

        var result = new RecoveryService(registry, executions, records).recover(forged);

        assertFalse(result.completed());
        assertTrue(result.message().contains("payload"));
        verify(records).requestMatches(original.requestId(), forged);
        verify(records, never()).recoveryOutcome(any());
        verify(records, never()).recordRecoveryAttempt(any(), any());
    }

}
