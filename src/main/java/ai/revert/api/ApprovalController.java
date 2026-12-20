package ai.revert.api;

import ai.revert.approval.ApprovalService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.UUID;

/** Deployment must authenticate approvers and bind decisionBy to the authenticated identity. */
@RestController
@RequestMapping("/api/v1/approvals")
public class ApprovalController {
    private final ApprovalService approvals;

    public ApprovalController(ApprovalService approvals) { this.approvals = approvals; }

    @PostMapping("/{approvalId}/decision")
    public ResponseEntity<ApprovalService.ApprovalRequest> decide(
            @PathVariable UUID approvalId, @RequestBody DecisionRequest request) {
        return ResponseEntity.ok(approvals.decide(approvalId, request.decisionBy(), request.approve(), request.reason()));
    }

    public record DecisionRequest(String decisionBy, boolean approve, String reason) {}
}
