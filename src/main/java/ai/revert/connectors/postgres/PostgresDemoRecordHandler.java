package ai.revert.connectors.postgres;

import ai.revert.core.model.ActionRequest;
import ai.revert.core.model.ActionStatus;
import ai.revert.core.model.ExecutionOutcome;
import ai.revert.core.spi.ActionHandler;
import ai.revert.core.spi.RecoveryHandler;
import org.springframework.jdbc.core.JdbcTemplate;
import java.util.Map;
import java.util.UUID;

/** Restricted demo connector: parameterized updates of one dedicated sample table only. */
public class PostgresDemoRecordHandler implements ActionHandler, RecoveryHandler {
    public static final String ACTION_ID = "postgres.demo.record.update";
    private final JdbcTemplate jdbc;

    public PostgresDemoRecordHandler(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    @Override public String actionDefinitionId() { return ACTION_ID; }

    @Override
    public Object captureBeforeState(ActionRequest request) {
        UUID id = itemId(request);
        String current = jdbc.query("SELECT value FROM revert_ai_demo_item WHERE id=?",
                rs -> rs.next() ? rs.getString(1) : null, id);
        if (current == null) throw new IllegalArgumentException("Demo record does not exist");
        return Map.of("id", id.toString(), "value", current);
    }

    @Override
    public ExecutionOutcome execute(ActionRequest request) {
        String desired = value(request);
        int updated = jdbc.update("UPDATE revert_ai_demo_item SET value=?, updated_at=now() WHERE id=?",
                desired, itemId(request));
        if (updated != 1) throw new IllegalArgumentException("Demo record does not exist");
        return new ExecutionOutcome(ActionStatus.SUCCEEDED, "Demo PostgreSQL record updated",
                Map.of("value", desired), null);
    }

    @Override
    public ConflictCheck verifyNoConflict(ActionRequest request, Object capturedState) {
        try {
            String current = currentValue(itemId(request));
            if (!value(request).equals(current))
                return new ConflictCheck(false, "Demo record changed after this action; refusing to overwrite newer edits");
            return new ConflictCheck(true, "Current value matches the action's intended result");
        } catch (RuntimeException exception) {
            return new ConflictCheck(false, "Unable to verify current demo record");
        }
    }

    @Override
    public RecoveryResult recover(ActionRequest request, Object capturedState) {
        if (!(capturedState instanceof Map<?, ?> state) || !(state.get("value") instanceof String prior))
            return new RecoveryResult(false, false, "Captured PostgreSQL demo state is malformed");
        int updated = jdbc.update("UPDATE revert_ai_demo_item SET value=?, updated_at=now() WHERE id=?",
                prior, itemId(request));
        if (updated != 1) return new RecoveryResult(false, false, "Demo record no longer exists");
        return new RecoveryResult(true, true, "Restored PostgreSQL demo record to captured before-state");
    }

    @Override
    public Verification verifyRecoveredState(ActionRequest request, Object capturedState, RecoveryResult result) {
        try {
            if (!(capturedState instanceof Map<?, ?> state) || !(state.get("value") instanceof String prior))
                return new Verification(false, "Captured PostgreSQL demo state is malformed");
            return prior.equals(currentValue(itemId(request)))
                    ? new Verification(true, "Database value matches captured before-state")
                    : new Verification(false, "Database value differs from captured before-state");
        } catch (RuntimeException exception) {
            return new Verification(false, "Unable to read demo record after recovery");
        }
    }

    private String currentValue(UUID id) {
        String value = jdbc.query("SELECT value FROM revert_ai_demo_item WHERE id=?",
                rs -> rs.next() ? rs.getString(1) : null, id);
        if (value == null) throw new IllegalArgumentException("Demo record does not exist");
        return value;
    }
    private UUID itemId(ActionRequest request) {
        Object value = request.payload().get("itemId");
        if (!(value instanceof String id)) throw new IllegalArgumentException("itemId UUID is required");
        try { return UUID.fromString(id); }
        catch (IllegalArgumentException exception) { throw new IllegalArgumentException("itemId must be a UUID"); }
    }
    private String value(ActionRequest request) {
        Object value = request.payload().get("value");
        if (!(value instanceof String text)) throw new IllegalArgumentException("value must be a string");
        return text;
    }
}