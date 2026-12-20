package ai.revert.api;

import ai.revert.core.model.ActionStatus;
import ai.revert.persistence.ActionRecordStore;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

/** Exposes a minimal receipt only to the authenticated actor who initiated the action. */
@RestController
@RequestMapping("/api/v1/actions")
public class ActionReceiptController {
    private final ActionRecordStore records;

    public ActionReceiptController(ActionRecordStore records) {
        this.records = records;
    }

    @GetMapping("/{recordId}")
    public ResponseEntity<ActionReceipt> getReceipt(@PathVariable UUID recordId, Authentication authentication) {
        var record = records.findForActor(recordId, authentication.getName());
        if (record == null) return ResponseEntity.notFound().build();
        return ResponseEntity.ok(new ActionReceipt(record.id(), record.actionDefinitionId(), record.target(),
                record.status(), record.riskLevel(), record.reversibility(), record.createdAt(), record.outcomeMessage()));
    }

    public record ActionReceipt(UUID id, String actionDefinitionId, String target, ActionStatus status,
                                String riskLevel, String reversibility, java.time.Instant createdAt,
                                String outcomeMessage) {}
}
