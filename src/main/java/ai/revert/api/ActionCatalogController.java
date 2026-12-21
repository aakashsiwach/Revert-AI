package ai.revert.api;

import ai.revert.core.ActionRegistry;
import ai.revert.core.model.ActionDefinition;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Lists registered action contracts without exposing handler code or connector credentials. */
@RestController
@RequestMapping("/api/v1/actions")
public class ActionCatalogController {
    private final ActionRegistry registry;
    public ActionCatalogController(ActionRegistry registry) { this.registry = registry; }

    @GetMapping
    public List<ActionDefinition> listActions() { return registry.definitions(); }
}