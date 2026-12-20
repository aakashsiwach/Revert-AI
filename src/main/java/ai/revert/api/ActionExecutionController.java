package ai.revert.api;

import ai.revert.core.ActionExecutionService;
import ai.revert.core.model.ActionRequest;
import ai.revert.core.model.ExecutionOutcome;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** Executes only actions registered by trusted application code; clients cannot submit arbitrary handlers. */
@RestController
@RequestMapping("/api/v1/actions")
public class ActionExecutionController {
    private final ActionExecutionService executionService;

    public ActionExecutionController(ActionExecutionService executionService) {
        this.executionService = executionService;
    }

    @PostMapping("/execute")
    public ResponseEntity<ExecutionOutcome> execute(@RequestBody ActionRequest request) {
        try {
            return ResponseEntity.ok(executionService.execute(request));
        } catch (IllegalArgumentException exception) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(new ExecutionOutcome(ai.revert.core.model.ActionStatus.FAILED, exception.getMessage(), java.util.Map.of(), null));
        }
    }
}
