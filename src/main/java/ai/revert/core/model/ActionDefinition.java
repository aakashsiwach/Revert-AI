package ai.revert.core.model;

import java.util.Objects;

/** Metadata contract for a registered action. Handler implementation is registered separately. */
public record ActionDefinition(
        String id,
        String version,
        String description,
        RiskLevel risk,
        Reversibility reversibility,
        boolean beforeStateRequired,
        boolean approvalRequired) {
    public ActionDefinition {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(version, "version");
        Objects.requireNonNull(description, "description");
        Objects.requireNonNull(risk, "risk");
        Objects.requireNonNull(reversibility, "reversibility");
        if (id.isBlank() || version.isBlank()) throw new IllegalArgumentException("id and version must not be blank");
        if (reversibility == Reversibility.UNKNOWN && risk == RiskLevel.LOW)
            throw new IllegalArgumentException("Unknown reversibility cannot be declared low risk");
    }
}
