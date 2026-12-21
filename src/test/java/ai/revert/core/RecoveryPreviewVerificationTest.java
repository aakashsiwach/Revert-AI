package ai.revert.core;

import ai.revert.core.model.*;
import ai.revert.core.spi.*;
import ai.revert.policy.ConservativePolicyEngine;
import ai.revert.persistence.ActionRecordStore;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RecoveryPreviewVerificationTest {
    private ActionRegistry registryWith(RecoveryHandler recovery) {
        ActionRegistry registry = new ActionRegistry();
        registry.register(new ActionDefinition("demo.recovery", "1", "preview test", RiskLevel.LOW,
                Reversibility.REVERSIBLE, false, false), new ActionHandler() {
            public String actionDefinitionId() { return "demo.recovery"; }
            public Object captureBeforeState(ActionRequest request) { return null; }
            public ExecutionOutcome execute(ActionRequest request) {
                return new ExecutionOutcome(ActionStatus.SUCCEEDED, "executed", Map.of(), null);
            }
        }, recovery);
        return registry;
    }

    @Test
    void previewChecksEligibilityWithoutExecutingRecovery() {
        RecoveryHandler handler = mock(RecoveryHandler.class);
        when(handler.actionDefinitionId()).thenReturn("demo.recovery");
        when(handler.verifyNoConflict(any(), any())).thenReturn(
                new RecoveryHandler.ConflictCheck(true, "no conflicting change"));
        ActionRegistry registry = registryWith(handler);
        ActionExecutionService executions = new ActionExecutionService(registry, new ConservativePolicyEngine());
        ActionRequest request = new ActionRequest(UUID.randomUUID(), "demo.recovery", "owner", "target", "key", Map.of());
        executions.execute(request);

        RecoveryService.RecoveryPlan plan = new RecoveryService(registry, executions).preview(request);

        assertTrue(plan.eligible());
        assertTrue(plan.conflictCheckPassed());
        assertEquals(ActionStatus.SUCCEEDED, plan.originalStatus());
        verify(handler, never()).recover(any(), any());
    }

    @Test
    void completedRecoveryIsMarkedVerifiedOnlyWhenHandlerVerificationPasses() {
        RecoveryHandler handler = new RecoveryHandler() {
            public String actionDefinitionId() { return "demo.recovery"; }
            public ConflictCheck verifyNoConflict(ActionRequest request, Object state) {
                return new ConflictCheck(true, "safe to restore");
            }
            public RecoveryResult recover(ActionRequest request, Object state) {
                return new RecoveryResult(true, true, "restored");
            }
            public Verification verifyRecoveredState(ActionRequest request, Object state, RecoveryResult result) {
                return new Verification(true, "target equals captured state");
            }
        };
        ActionRegistry registry = registryWith(handler);
        ActionExecutionService executions = new ActionExecutionService(registry, new ConservativePolicyEngine());
        ActionRequest request = new ActionRequest(UUID.randomUUID(), "demo.recovery", "owner", "target", "key", Map.of());
        executions.execute(request);

        RecoveryService.RecoveryOutcome outcome = new RecoveryService(registry, executions).recover(request);

        assertTrue(outcome.completed());
        assertTrue(outcome.exactRestore());
        assertTrue(outcome.verified());
        assertTrue(outcome.message().contains("verification passed"));
    }

    @Test
    void recoveryWithoutVerificationRemainsExplicitlyUnverified() {
        RecoveryHandler handler = new RecoveryHandler() {
            public String actionDefinitionId() { return "demo.recovery"; }
            public ConflictCheck verifyNoConflict(ActionRequest request, Object state) {
                return new ConflictCheck(true, "safe");
            }
            public RecoveryResult recover(ActionRequest request, Object state) {
                return new RecoveryResult(true, true, "restored");
            }
        };
        ActionRegistry registry = registryWith(handler);
        ActionExecutionService executions = new ActionExecutionService(registry, new ConservativePolicyEngine());
        ActionRequest request = new ActionRequest(UUID.randomUUID(), "demo.recovery", "owner", "target", "key", Map.of());
        executions.execute(request);

        RecoveryService.RecoveryOutcome outcome = new RecoveryService(registry, executions).recover(request);

        assertTrue(outcome.completed());
        assertFalse(outcome.verified());
        assertTrue(outcome.message().contains("not verified"));
    }
    @Test
    void failedRecoveryCanRetryAfterFreshConflictCheckAndSuccessfulResultIsCached() {
        java.util.concurrent.atomic.AtomicInteger calls = new java.util.concurrent.atomic.AtomicInteger();
        RecoveryHandler handler = new RecoveryHandler() {
            public String actionDefinitionId() { return "demo.recovery"; }
            public ConflictCheck verifyNoConflict(ActionRequest request, Object state) {
                return new ConflictCheck(true, "still safe");
            }
            public RecoveryResult recover(ActionRequest request, Object state) {
                if (calls.incrementAndGet() == 1) return new RecoveryResult(false, false, "temporary failure");
                return new RecoveryResult(true, true, "restored");
            }
        };
        ActionRegistry registry = registryWith(handler);
        ActionExecutionService executions = new ActionExecutionService(registry, new ConservativePolicyEngine());
        ActionRequest request = new ActionRequest(UUID.randomUUID(), "demo.recovery", "owner", "target", "key", Map.of());
        executions.execute(request);
        RecoveryService service = new RecoveryService(registry, executions);

        assertFalse(service.recover(request).completed());
        RecoveryService.RecoveryOutcome retried = service.recover(request);

        assertTrue(retried.completed());
        assertEquals(2, calls.get());
        assertTrue(service.recover(request).completed());
        assertEquals(2, calls.get(), "completed recovery must be cached and not rerun");
    }

    @Test
    void durableRecoveryLeaseBlocksSecondWorkerBeforeHandlerMutation() {
        RecoveryHandler handler = new RecoveryHandler() {
            public String actionDefinitionId() { return "demo.recovery"; }
            public ConflictCheck verifyNoConflict(ActionRequest request, Object state) {
                return new ConflictCheck(true, "safe");
            }
            public RecoveryResult recover(ActionRequest request, Object state) {
                fail("handler must not run while another worker owns the lease");
                return null;
            }
        };
        ActionRegistry registry = registryWith(handler);
        ActionExecutionService executions = new ActionExecutionService(registry, new ConservativePolicyEngine());
        ActionRequest request = new ActionRequest(UUID.randomUUID(), "demo.recovery", "owner", "target", "key", Map.of());
        executions.execute(request);
        ActionRecordStore records = mock(ActionRecordStore.class);
        when(records.findForActor(request.requestId(), "owner")).thenReturn(
                new ActionRecordStore.ActionRecordView(request.requestId(), "demo.recovery", "owner", "target",
                        ActionStatus.SUCCEEDED, "LOW", "REVERSIBLE", java.time.Instant.now(), "executed"));
        when(records.requestMatches(request.requestId(), request)).thenReturn(true);
        when(records.claimRecovery(eq(request.requestId()), any(), any())).thenReturn(false);

        RecoveryService.RecoveryOutcome outcome = new RecoveryService(registry, executions, records).recover(request);

        assertFalse(outcome.completed());
        assertTrue(outcome.message().contains("in progress"));
        verify(records).claimRecovery(eq(request.requestId()), any(), any());
        verify(records, never()).recordRecoveryAttempt(any(), any());
    }

}