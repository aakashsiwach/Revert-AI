package ai.revert.api;

import ai.revert.core.ActionRegistry;
import ai.revert.core.model.ActionDefinition;
import ai.revert.core.model.Reversibility;
import ai.revert.core.model.RiskLevel;
import ai.revert.core.spi.ActionHandler;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ActionCatalogControllerTest {
    @Test
    void catalogListsOnlyRegisteredContractsInStableOrder() {
        ActionRegistry registry = new ActionRegistry();
        registry.register(new ActionDefinition("z.action", "1", "Z", RiskLevel.LOW, Reversibility.REVERSIBLE, false, false),
                handler("z.action"), null);
        registry.register(new ActionDefinition("a.action", "1", "A", RiskLevel.HIGH, Reversibility.UNKNOWN, false, true),
                handler("a.action"), null);

        var result = new ActionCatalogController(registry).listActions();

        assertEquals(2, result.size());
        assertEquals("a.action", result.get(0).id());
        assertEquals("z.action", result.get(1).id());
    }

    private ActionHandler handler(String id) {
        return new ActionHandler() {
            public String actionDefinitionId() { return id; }
            public Object captureBeforeState(ai.revert.core.model.ActionRequest request) { return null; }
            public ai.revert.core.model.ExecutionOutcome execute(ai.revert.core.model.ActionRequest request) {
                return new ai.revert.core.model.ExecutionOutcome(ai.revert.core.model.ActionStatus.SUCCEEDED, "ok", Map.of(), null);
            }
        };
    }
}