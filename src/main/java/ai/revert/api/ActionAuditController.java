package ai.revert.api;

import ai.revert.persistence.ActionRecordStore;\nimport ai.revert.persistence.AuditIntegrityService;\nimport org.springframework.beans.factory.annotation.Autowired;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

/** Returns a metadata-only audit timeline to the authenticated action owner. */
@RestController
@RequestMapping("/api/v1/actions")
public class ActionAuditController {
    private final ActionRecordStore records;\n    private AuditIntegrityService integrityService;

    public ActionAuditController(ActionRecordStore records) {
        this.records = records;
    }

    @GetMapping("/{recordId}/audit")
    public ResponseEntity<List<AuditEvent>> getAudit(@PathVariable UUID recordId, Authentication authentication) {
        var events = records.auditForActor(recordId, authentication.getName());
        // Empty history is indistinguishable from a missing or foreign action record.
        if (events.isEmpty()) return ResponseEntity.notFound().build();
        return ResponseEntity.ok(events.stream()
                .map(event -> new AuditEvent(event.id(), event.eventType(), event.actor(), event.occurredAt()))
                .toList());
    }

    @GetMapping(\"/{recordId}/audit/integrity\")\n    public ResponseEntity<AuditIntegrityService.Verification> verifyIntegrity(@PathVariable UUID recordId, Authentication authentication) {\n        if (records.findForActor(recordId, authentication.getName()) == null) return ResponseEntity.notFound().build();\n        return ResponseEntity.ok(integrityService.verify(recordId));\n    }\n\n    public record AuditEvent(long id, String eventType, String actor, Instant occurredAt) {}
}
