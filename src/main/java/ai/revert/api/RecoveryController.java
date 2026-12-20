package ai.revert.api;

import ai.revert.core.RecoveryService;
import ai.revert.core.model.ActionRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** Recovery is delegated to trusted registered handlers; callers must authenticate and authorize at deployment boundary. */
@RestController
@RequestMapping("/api/v1/actions")
public class RecoveryController {
    private final RecoveryService recoveryService;

    public RecoveryController(RecoveryService recoveryService) {
        this.recoveryService = recoveryService;
    }

    @PostMapping("/recover")
    public ResponseEntity<RecoveryService.RecoveryOutcome> recover(@RequestBody ActionRequest originalRequest) {
        return ResponseEntity.ok(recoveryService.recover(originalRequest));
    }
}
