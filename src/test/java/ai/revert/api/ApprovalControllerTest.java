package ai.revert.api;

import ai.revert.approval.ApprovalService;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ApprovalControllerTest {
    @Test
    void requesterRoleCannotMakeApprovalDecision() {
        ApprovalService service = mock(ApprovalService.class);
        ApprovalController controller = new ApprovalController(service);
        Authentication authentication = mock(Authentication.class);
        when(authentication.getName()).thenReturn("requester");
        doReturn(java.util.Collections.singleton(new SimpleGrantedAuthority("ROLE_API"))).when(authentication).getAuthorities();

        var response = controller.decide(UUID.randomUUID(), new ApprovalController.DecisionRequest(true, "ok"), authentication);

        assertEquals(403, response.getStatusCode().value());
        verifyNoInteractions(service);
    }
}