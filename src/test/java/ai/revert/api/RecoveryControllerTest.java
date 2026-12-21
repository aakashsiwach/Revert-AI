package ai.revert.api;

import ai.revert.core.RecoveryService;
import ai.revert.core.model.ActionStatus;
import ai.revert.core.model.Reversibility;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.Authentication;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RecoveryControllerTest {
    @Test
    void previewUsesAuthenticatedActorInsteadOfRequestBodyActor() {
        RecoveryService service = mock(RecoveryService.class);
        RecoveryController controller = new RecoveryController(service);
        Authentication authentication = mock(Authentication.class);
        when(authentication.getName()).thenReturn("trusted-user");
        UUID requestId = UUID.randomUUID();
        var body = new RecoveryController.RecoveryRequest(requestId, "demo.action", "target", "key", Map.of());
        var plan = new RecoveryService.RecoveryPlan(requestId, "demo.action", "target", Reversibility.REVERSIBLE,
                ActionStatus.SUCCEEDED, true, true, true, "safe");

        when(service.preview(any())).thenReturn(plan);
        var response = controller.preview(body, authentication);

        assertEquals(plan, response.getBody());
        var captor = org.mockito.ArgumentCaptor.forClass(ai.revert.core.model.ActionRequest.class);
        verify(service).preview(captor.capture());
        assertEquals("trusted-user", captor.getValue().actor());
        assertEquals(requestId, captor.getValue().requestId());
    }

    @Test
    void recoveryStatusReturnsNotFoundWhenServiceDoesNotFindOwnedResult() {
        RecoveryService service = mock(RecoveryService.class);
        RecoveryController controller = new RecoveryController(service);
        Authentication authentication = mock(Authentication.class);
        when(authentication.getName()).thenReturn("owner");
        UUID recordId = UUID.randomUUID();
        when(service.recoveryStatus(recordId, "owner")).thenReturn(null);

        var response = controller.recoveryStatus(recordId, authentication);

        assertEquals(404, response.getStatusCode().value());
    }
    @Test
    void recoveryAttemptsReturnsNotFoundForNoOwnerVisibleHistory() {
        RecoveryService service = mock(RecoveryService.class);
        RecoveryController controller = new RecoveryController(service);
        Authentication authentication = mock(Authentication.class);
        when(authentication.getName()).thenReturn("owner");
        UUID recordId = UUID.randomUUID();
        when(service.recoveryAttempts(recordId, "owner")).thenReturn(java.util.List.of());

        var response = controller.recoveryAttempts(recordId, authentication);

        assertEquals(404, response.getStatusCode().value());
        verify(service).recoveryAttempts(recordId, "owner");
    }

}