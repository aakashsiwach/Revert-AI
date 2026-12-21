package ai.revert.policy;

import ai.revert.core.model.*;
import org.junit.jupiter.api.Test;
import java.util.Map;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class ConservativePolicyEngineTest {
    private final ConservativePolicyEngine policy = new ConservativePolicyEngine();
    private ActionRequest request() {
        return new ActionRequest(UUID.randomUUID(), "test.action", "actor", "target", "key", Map.of());
    }

    @Test
    void lowRiskIrreversibleActionStillRequiresHumanApproval() {
        var definition = new ActionDefinition("test.action", "1", "irreversible", RiskLevel.LOW,
                Reversibility.IRREVERSIBLE, false, false);
        var result = policy.evaluate(definition, request());
        assertEquals(PolicyDecision.REQUIRE_APPROVAL, result.decision());
        assertTrue(result.reason().contains("Irreversible"));
    }

    @Test
    void irreversibleActionCannotClaimRollbackSnapshotAsSafetyGuarantee() {
        var definition = new ActionDefinition("test.action", "1", "irreversible with snapshot", RiskLevel.LOW,
                Reversibility.IRREVERSIBLE, true, false);
        var result = policy.evaluate(definition, request());
        assertEquals(PolicyDecision.DENY, result.decision());
    }

    @Test
    void lowRiskDeclaredReversibleActionCanProceedWithoutApproval() {
        var definition = new ActionDefinition("test.action", "1", "reversible", RiskLevel.LOW,
                Reversibility.REVERSIBLE, false, false);
        assertEquals(PolicyDecision.ALLOW, policy.evaluate(definition, request()).decision());
    }
}