package ai.revert.api;

import ai.revert.core.ActionExecutionService;
import ai.revert.core.model.ActionRequest;
import ai.revert.core.model.ExecutionOutcome;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.util.Map;
import java.util.UUID;

/** Runs only trusted registered handlers; actor identity is taken from authenticated API principal. */
@RestController
@RequestMapping("/api/v1/actions")
public class ActionExecutionController {
    private final ActionExecutionService executionService;

    public ActionExecutionController(ActionExecutionService executionService) {
        this.executionService = executionService;
    }

    @PostMapping("/execute")
    public ResponseEntity<ExecutionOutcome> execute(@RequestBody ExecuteRequest body, Authentication authentication) {
        ActionRequest request = new ActionRequest(body.requestId(), body.actionDefinitionId(), authentication.getName(),
                body.target(), body.idempotencyKey(), body.payload());
        try {
            ExecutionOutcome outcome = executionService.execute(request);
            java.util.Map<String, Object> evidence = new java.util.HashMap<>(outcome.evidence());
            evidence.put("recordId", executionService.recordId(request.requestId()).toString());
            return ResponseEntity.ok(new ExecutionOutcome(outcome.status(), outcome.message(), evidence, outcome.observedAt()));
        } catch (IllegalArgumentException exception) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(new ExecutionOutcome(ai.revert.core.model.ActionStatus.FAILED, exception.getMessage(), Map.of(), null));
        }
    }

    public record ExecuteRequest(UUID requestId, String actionDefinitionId, String target,
                                String idempotencyKey, Map<String, Object> payload) {}
}
