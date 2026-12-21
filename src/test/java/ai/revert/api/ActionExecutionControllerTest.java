package ai.revert.api;

import ai.revert.core.ActionExecutionService;
import ai.revert.core.model.ActionStatus;
import ai.revert.core.model.ExecutionOutcome;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.Authentication;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ActionExecutionControllerTest {
    @Test
    void successfulExecutionResponseIncludesReceiptIdForStatusAndAuditLookups() {
        ActionExecutionService service = mock(ActionExecutionService.class);
        ActionExecutionController controller = new ActionExecutionController(service);
        Authentication authentication = mock(Authentication.class);
        when(authentication.getName()).thenReturn("owner");
        UUID requestId = UUID.randomUUID();
        when(service.execute(any())).thenReturn(new ExecutionOutcome(ActionStatus.SUCCEEDED, "done", Map.of("changed", true), null));
        when(service.recordId(requestId)).thenReturn(requestId);
        var body = new ActionExecutionController.ExecuteRequest(requestId, "demo.action", "target", "key", Map.of());

        var response = controller.execute(body, authentication);

        assertEquals(ActionStatus.SUCCEEDED, response.getBody().status());
        assertEquals("true", response.getBody().evidence().get("changed").toString());
        assertEquals(requestId.toString(), response.getBody().evidence().get("recordId"));
    }
}