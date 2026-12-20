package ai.revert.core.model;

import java.time.Instant;
import java.util.Map;

public record ExecutionOutcome(ActionStatus status, String message, Map<String, Object> evidence, Instant observedAt) {
    public ExecutionOutcome {
        if (status != ActionStatus.SUCCEEDED && status != ActionStatus.FAILED
                && status != ActionStatus.PARTIAL && status != ActionStatus.UNKNOWN_OUTCOME)
            throw new IllegalArgumentException("Outcome must be a terminal execution status");
        evidence = evidence == null ? Map.of() : Map.copyOf(evidence);
        observedAt = observedAt == null ? Instant.now() : observedAt;
    }
}
