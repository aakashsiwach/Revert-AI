package ai.revert.core.model;

import java.time.Instant;
import java.util.Map;

/** Outcome envelope may represent terminal execution or a lifecycle wait such as human approval. */
public record ExecutionOutcome(ActionStatus status, String message, Map<String, Object> evidence, Instant observedAt) {
    public ExecutionOutcome {
        if (status == null) throw new IllegalArgumentException("status required");
        evidence = evidence == null ? Map.of() : Map.copyOf(evidence);
        observedAt = observedAt == null ? Instant.now() : observedAt;
    }
}
