package ai.revert.api;

import ai.revert.core.RecoveryService;
import ai.revert.core.model.ActionRequest;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

/** Recovery requests are tied to the authenticated actor; connector conflict checks gate restore. */
@RestController
@RequestMapping("/api/v1/actions")
public class RecoveryController {
    private final RecoveryService recoveryService;
    public RecoveryController(RecoveryService recoveryService) { this.recoveryService = recoveryService; }

    @PostMapping("/recover/preview")
    public ResponseEntity<RecoveryService.RecoveryPlan> preview(@RequestBody RecoveryRequest body, Authentication authentication) {
        ActionRequest request = new ActionRequest(body.requestId(), body.actionDefinitionId(), authentication.getName(),
                body.target(), body.idempotencyKey(), body.payload());
        return ResponseEntity.ok(recoveryService.preview(request));
    }

    public ResponseEntity<RecoveryService.RecoveryOutcome> recover(RecoveryRequest body, Authentication authentication) {
        return recover(body, authentication, null);
    }

    @PostMapping("/recover")
    public ResponseEntity<RecoveryService.RecoveryOutcome> recover(@RequestBody RecoveryRequest body, Authentication authentication,
            @RequestHeader(value = "Idempotency-Key", required = false) String recoveryIdempotencyKey) {
        ActionRequest request = new ActionRequest(body.requestId(), body.actionDefinitionId(), authentication.getName(),
                body.target(), body.idempotencyKey(), body.payload());
        return ResponseEntity.ok(recoveryService.recover(request, recoveryIdempotencyKey));
    }

    @GetMapping("/{recordId}/recovery/attempts")
    public ResponseEntity<java.util.List<ai.revert.persistence.ActionRecordStore.RecoveryAttemptView>> recoveryAttempts(
            @PathVariable UUID recordId, Authentication authentication) {
        var attempts = recoveryService.recoveryAttempts(recordId, authentication.getName());
        return attempts.isEmpty() ? ResponseEntity.notFound().build() : ResponseEntity.ok(attempts);
    }

    @GetMapping("/{recordId}/recovery")
    public ResponseEntity<RecoveryService.RecoveryOutcome> recoveryStatus(@PathVariable UUID recordId, Authentication authentication) {
        RecoveryService.RecoveryOutcome outcome = recoveryService.recoveryStatus(recordId, authentication.getName());
        return outcome == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(outcome);
    }
    public record RecoveryRequest(UUID requestId, String actionDefinitionId, String target, String idempotencyKey, Map<String, Object> payload) {}
}