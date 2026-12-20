package ai.revert.core.spi;

import ai.revert.core.model.ActionDefinition;
import ai.revert.core.model.ActionRequest;
import ai.revert.core.model.PolicyDecision;

public interface PolicyEngine {
    PolicyResult evaluate(ActionDefinition definition, ActionRequest request);
    record PolicyResult(PolicyDecision decision, String reason) {}
}
