package ai.revert.api;

import ai.revert.persistence.ActionRecordStore;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ActionAuditControllerTest {
    @Test void auditTimelineIsScopedToAuthenticatedActorAndOmitsEventDetails() {
        ActionRecordStore store = mock(ActionRecordStore.class);
        var controller = new ActionAuditController(store);
        UUID id = UUID.randomUUID();
        when(store.auditForActor(id, "alice")).thenReturn(List.of(
                new ActionRecordStore.AuditEventView(4, "ACTION_CREATED", "alice", "{\"payload\":\"sensitive\"}",
                        Instant.parse("2026-12-20T10:00:00Z")),
                new ActionRecordStore.AuditEventView(5, "ACTION_EXECUTING", "system", "{\"secret\":\"hidden\"}",
                        Instant.parse("2026-12-20T10:00:01Z"))));

        var response = controller.getAudit(id, UsernamePasswordAuthenticationToken.authenticated("alice", "n/a", List.of()));
        assertEquals(200, response.getStatusCode().value());
        assertEquals(2, response.getBody().size());
        assertEquals("ACTION_CREATED", response.getBody().get(0).eventType());
        assertFalse(response.getBody().get(0).toString().contains("sensitive"));
        verify(store).auditForActor(id, "alice");
    }

    @Test void missingOrForeignAuditHistoryReturnsNotFound() {
        ActionRecordStore store = mock(ActionRecordStore.class);
        var controller = new ActionAuditController(store);
        UUID id = UUID.randomUUID();
        when(store.auditForActor(id, "bob")).thenReturn(List.of());

        var response = controller.getAudit(id, UsernamePasswordAuthenticationToken.authenticated("bob", "n/a", List.of()));
        assertEquals(404, response.getStatusCode().value());
        assertNull(response.getBody());
    }
    @Test void integrityEndpointIsOwnerScopedAndReturnsOnlyVerificationMetadata() {
        ActionRecordStore store = mock(ActionRecordStore.class);
        ai.revert.persistence.AuditIntegrityService integrity = mock(ai.revert.persistence.AuditIntegrityService.class);
        var controller = new ActionAuditController(store);
        controller.setIntegrityService(integrity);
        UUID id = UUID.randomUUID();
        when(store.findForActor(id, "alice")).thenReturn(new ActionRecordStore.ActionRecordView(
                id, "demo.action", "alice", "target", ai.revert.core.model.ActionStatus.SUCCEEDED,
                "LOW", "REVERSIBLE", Instant.now(), "done"));
        when(integrity.verify(id)).thenReturn(new ai.revert.persistence.AuditIntegrityService.Verification(true, 5, "Hash chain verified"));

        var response = controller.verifyIntegrity(id, UsernamePasswordAuthenticationToken.authenticated("alice", "n/a", List.of()));

        assertEquals(200, response.getStatusCode().value());
        assertTrue(response.getBody().verified());
        assertEquals(5, response.getBody().verifiedEventCount());
        verify(integrity).verify(id);
    }

}
