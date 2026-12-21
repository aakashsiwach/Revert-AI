package ai.revert.connectors.postgres;

import ai.revert.core.model.ActionRequest;
import ai.revert.core.model.ActionStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import java.util.Map;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Transactional
class PostgresDemoRecordHandlerTest {
    @Autowired JdbcTemplate jdbc;

    @Test
    void demoRecordMutationCapturesStateChecksConflictsAndRestoresExactly() {
        UUID itemId = UUID.randomUUID();
        jdbc.update("INSERT INTO revert_ai_demo_item(id, value) VALUES (?, ?)", itemId, "before");
        var request = new ActionRequest(UUID.randomUUID(), PostgresDemoRecordHandler.ACTION_ID, "tester",
                "demo-item:" + itemId, "pg-demo-" + itemId, Map.of("itemId", itemId.toString(), "value", "after"));
        var handler = new PostgresDemoRecordHandler(jdbc);

        Object snapshot = handler.captureBeforeState(request);
        var execution = handler.execute(request);
        var conflict = handler.verifyNoConflict(request, snapshot);
        var recovery = handler.recover(request, snapshot);
        var verification = handler.verifyRecoveredState(request, snapshot, recovery);

        assertEquals(ActionStatus.SUCCEEDED, execution.status());
        assertTrue(conflict.safeToRecover());
        assertTrue(recovery.completed());
        assertTrue(recovery.exactRestore());
        assertTrue(verification.verified());
        assertEquals("before", jdbc.queryForObject("SELECT value FROM revert_ai_demo_item WHERE id=?", String.class, itemId));
    }

    @Test
    void conflictCheckRefusesRecoveryAfterNewerExternalEdit() {
        UUID itemId = UUID.randomUUID();
        jdbc.update("INSERT INTO revert_ai_demo_item(id, value) VALUES (?, ?)", itemId, "before");
        var request = new ActionRequest(UUID.randomUUID(), PostgresDemoRecordHandler.ACTION_ID, "tester",
                "demo-item:" + itemId, "pg-conflict-" + itemId, Map.of("itemId", itemId.toString(), "value", "agent-update"));
        var handler = new PostgresDemoRecordHandler(jdbc);
        Object snapshot = handler.captureBeforeState(request);
        handler.execute(request);
        jdbc.update("UPDATE revert_ai_demo_item SET value=? WHERE id=?", "human-edit", itemId);

        var conflict = handler.verifyNoConflict(request, snapshot);

        assertFalse(conflict.safeToRecover());
        assertEquals("human-edit", jdbc.queryForObject("SELECT value FROM revert_ai_demo_item WHERE id=?", String.class, itemId));
    }
}