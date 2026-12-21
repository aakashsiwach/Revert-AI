package ai.revert.core;

import ai.revert.persistence.ActionRecordStore;
import ai.revert.policy.ConservativePolicyEngine;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RecoveryStatusTest {
    @Test
    void statusRequiresOwnedReceiptBeforeReadingPersistedRecoveryOutcome() {
        ActionRecordStore records = mock(ActionRecordStore.class);
        UUID recordId = UUID.randomUUID();
        RecoveryService service = new RecoveryService(new ActionRegistry(),
                new ActionExecutionService(new ActionRegistry(), new ConservativePolicyEngine()), records, null);
        when(records.findForActor(recordId, "intruder")).thenReturn(null);

        assertNull(service.recoveryStatus(recordId, "intruder"));

        verify(records).findForActor(recordId, "intruder");
        verify(records, never()).recoveryOutcome(recordId);
    }

    @Test
    void statusReturnsPersistedRecoveryOutcomeForOwner() {
        ActionRecordStore records = mock(ActionRecordStore.class);
        UUID recordId = UUID.randomUUID();
        when(records.findForActor(recordId, "owner")).thenReturn(
                new ActionRecordStore.ActionRecordView(recordId, "demo.action", "owner", "target",
                        ai.revert.core.model.ActionStatus.SUCCEEDED, "LOW", "REVERSIBLE", Instant.now(), "done"));
        when(records.recoveryOutcome(recordId)).thenReturn(
                new ActionRecordStore.RecoveryOutcome(true, true, "restored", Instant.now()));
        RecoveryService service = new RecoveryService(new ActionRegistry(),
                new ActionExecutionService(new ActionRegistry(), new ConservativePolicyEngine()), records, null);

        RecoveryService.RecoveryOutcome status = service.recoveryStatus(recordId, "owner");

        assertNotNull(status);
        assertTrue(status.completed());
        assertTrue(status.exactRestore());
        assertEquals("restored", status.message());
        verify(records).findForActor(recordId, "owner");
        verify(records).recoveryOutcome(recordId);
    }
}