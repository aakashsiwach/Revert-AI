package ai.revert.core.model;

import java.util.Map;
import java.util.UUID;

/** Minimal request envelope. Payload schema belongs to the registered action handler. */
public record ActionRequest(
        UUID requestId,
        String actionDefinitionId,
        String actor,
        String target,
        String idempotencyKey,
        Map<String, Object> payload) {
    public ActionRequest {
        if (requestId == null) requestId = UUID.randomUUID();
        if (actionDefinitionId == null || actionDefinitionId.isBlank()) throw new IllegalArgumentException("actionDefinitionId required");
        if (actor == null || actor.isBlank()) throw new IllegalArgumentException("actor required");
        if (target == null || target.isBlank()) throw new IllegalArgumentException("target required");
        if (idempotencyKey == null || idempotencyKey.isBlank()) throw new IllegalArgumentException("idempotencyKey required");
        payload = payload == null ? Map.of() : Map.copyOf(payload);
    }
}
