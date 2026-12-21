package ai.revert.core;

import ai.revert.core.model.*;
import ai.revert.core.spi.ActionHandler;
import ai.revert.persistence.ActionRecordStore;
import ai.revert.policy.ConservativePolicyEngine;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ActionExecutionLeaseTest {
    @Test
    void executionReturnsUnknownAndNeverMutatesWhenAnotherWorkerOwnsLease() {
        ActionRegistry registry = new ActionRegistry();
        var definition = new ActionDefinition("demo.locked", "1", "leased mutation", RiskLevel.LOW,
                Reversibility.REVERSIBLE, false, false);
        AtomicInteger calls = new AtomicInteger();
        registry.register(definition, new ActionHandler() {
            public String actionDefinitionId() { return "demo.locked"; }
            public Object captureBeforeState(ActionRequest request) { return null; }
            public ExecutionOutcome execute(ActionRequest request) {
                calls.incrementAndGet();
                return new ExecutionOutcome(ActionStatus.SUCCEEDED, "done", Map.of(), null);
            }
        }, null);
        ActionRecordStore records = mock(ActionRecordStore.class);
        ActionRequest request = new ActionRequest(UUID.randomUUID(), definition.id(), "owner", "target", "key", Map.of());
        when(records.create(request, definition)).thenReturn(new ActionRecordStore.RecordCreation(request.requestId(), true));
        when(records.claimExecution(eq(request.requestId()), any(), any())).thenReturn(false);
        var service = new ActionExecutionService(registry, new ConservativePolicyEngine(), records);

        var result = service.execute(request);

        assertEquals(ActionStatus.UNKNOWN_OUTCOME, result.status());
        assertTrue(result.message().contains("Another worker"));
        assertEquals(0, calls.get());
        verify(records, never()).markExecuting(any());
        verify(records, never()).releaseExecution(any(), any());
    }
}