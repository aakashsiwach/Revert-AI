package ai.revert.api;

import ai.revert.core.model.ActionStatus;
import ai.revert.persistence.ActionRecordStore;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ActionReceiptControllerTest {
    @Test void receiptIsReturnedOnlyForAuthenticatedOwner() {
        ActionRecordStore store = mock(ActionRecordStore.class);
        var controller = new ActionReceiptController(store);
        UUID id = UUID.randomUUID();
        var record = new ActionRecordStore.ActionRecordView(id, "demo.action", "alice", "resource-1",
                ActionStatus.SUCCEEDED, "LOW", "REVERSIBLE", Instant.parse("2026-01-01T00:00:00Z"), "completed");
        when(store.findForActor(id, "alice")).thenReturn(record);

        var response = controller.getReceipt(id, UsernamePasswordAuthenticationToken.authenticated("alice", "n/a", java.util.List.of()));
        assertEquals(200, response.getStatusCode().value());
        assertEquals("resource-1", response.getBody().target());
        verify(store).findForActor(id, "alice");
    }

    @Test void missingOrForeignReceiptReturnsNotFound() {
        ActionRecordStore store = mock(ActionRecordStore.class);
        var controller = new ActionReceiptController(store);
        UUID id = UUID.randomUUID();
        when(store.findForActor(id, "bob")).thenReturn(null);

        var response = controller.getReceipt(id, UsernamePasswordAuthenticationToken.authenticated("bob", "n/a", java.util.List.of()));
        assertEquals(404, response.getStatusCode().value());
        assertNull(response.getBody());
    }
}
