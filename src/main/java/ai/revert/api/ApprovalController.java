package ai.revert.api;

import ai.revert.approval.ApprovalService;
import org.springframework.http.ResponseEntity;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.util.UUID;

/** Approver identity comes from Spring Security, never from client-supplied request data. */
@RestController
@RequestMapping("/api/v1/approvals")
public class ApprovalController {
    private final ApprovalService approvals;

    public ApprovalController(ApprovalService approvals) { this.approvals = approvals; }

    @PostMapping("/{approvalId}/decision")
    public ResponseEntity<ApprovalService.ApprovalRequest> decide(
            @PathVariable UUID approvalId, @RequestBody DecisionRequest request, Authentication authentication) {
        boolean approver = authentication.getAuthorities().stream()
                .anyMatch(authority -> authority.getAuthority().equals("ROLE_APPROVER"));
        if (!approver) return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        return ResponseEntity.ok(approvals.decide(approvalId, authentication.getName(), request.approve(), request.reason()));
    }

    public record DecisionRequest(boolean approve, String reason) {}
}
