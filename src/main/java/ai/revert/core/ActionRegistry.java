package ai.revert.core;

import ai.revert.core.model.ActionDefinition;
import ai.revert.core.spi.ActionHandler;
import ai.revert.core.spi.RecoveryHandler;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** In-process registry. Durable/versioned registry is planned for a later milestone. */
public class ActionRegistry {
    private final Map<String, ActionDefinition> definitions = new ConcurrentHashMap<>();
    private final Map<String, ActionHandler> handlers = new ConcurrentHashMap<>();
    private final Map<String, RecoveryHandler> recoveryHandlers = new ConcurrentHashMap<>();

    public void register(ActionDefinition definition, ActionHandler handler, RecoveryHandler recovery) {
        if (!definition.id().equals(handler.actionDefinitionId())) throw new IllegalArgumentException("Handler ID must match definition ID");
        if (recovery != null && !definition.id().equals(recovery.actionDefinitionId())) throw new IllegalArgumentException("Recovery handler ID must match definition ID");
        if (definitions.putIfAbsent(definition.id(), definition) != null) throw new IllegalStateException("Action already registered: " + definition.id());
        handlers.put(definition.id(), handler);
        if (recovery != null) recoveryHandlers.put(definition.id(), recovery);
    }
    public ActionDefinition definition(String id) { return definitions.get(id); }
    public java.util.List<ActionDefinition> definitions() {
        return definitions.values().stream().sorted(java.util.Comparator.comparing(ActionDefinition::id)).toList();
    }
    public ActionHandler handler(String id) { return handlers.get(id); }
    public RecoveryHandler recoveryHandler(String id) { return recoveryHandlers.get(id); }
}
