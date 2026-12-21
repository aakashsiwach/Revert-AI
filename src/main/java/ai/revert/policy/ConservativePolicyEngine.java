package ai.revert.policy;

import ai.revert.core.model.*;
import ai.revert.core.spi.PolicyEngine;

/** Conservative baseline policy; production rules/configuration and identity checks remain future work. */
public class ConservativePolicyEngine implements PolicyEngine {
    @Override public PolicyResult evaluate(ActionDefinition definition, ActionRequest request) {
        if (definition.risk() == RiskLevel.UNKNOWN || definition.reversibility() == Reversibility.UNKNOWN)
            return new PolicyResult(PolicyDecision.REQUIRE_APPROVAL, "Risk or reversibility is unknown");
        if (definition.reversibility() == Reversibility.IRREVERSIBLE)
            return new PolicyResult(PolicyDecision.REQUIRE_APPROVAL, "Irreversible action requires explicit human approval");
        if (definition.risk() == RiskLevel.CRITICAL || definition.risk() == RiskLevel.HIGH || definition.approvalRequired())
            return new PolicyResult(PolicyDecision.REQUIRE_APPROVAL, "High-impact action requires human approval");
        if (definition.beforeStateRequired() && definition.reversibility() == Reversibility.IRREVERSIBLE)
            return new PolicyResult(PolicyDecision.DENY, "Irreversible action cannot require a rollback snapshot as its safety guarantee");
        return new PolicyResult(PolicyDecision.ALLOW, "Baseline policy allows this declared action");
    }
}
