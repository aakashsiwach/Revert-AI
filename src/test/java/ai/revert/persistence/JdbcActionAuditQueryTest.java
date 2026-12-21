package ai.revert.persistence;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Transactional
class JdbcActionAuditQueryTest {
    @Autowired JdbcTemplate jdbc;
    @Autowired ActionRecordStore records;

    @Test void auditQueryReturnsEventsOnlyForTheActionOwnerInAppendOrder() {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO action_record
                  (id, action_definition_id, action_definition_version, actor, target, idempotency_key,
                   risk_level, reversibility, status)
                VALUES (?, 'test.audit', '1', 'alice', 'resource', ?, 'LOW', 'REVERSIBLE', 'SUCCEEDED')
                """, id, "audit-" + id);
        jdbc.update("""
                INSERT INTO action_audit_event (action_record_id, event_type, actor, detail)
                VALUES (?, 'ACTION_CREATED', 'alice', '{}'::jsonb), (?, 'ACTION_EXECUTING', 'system', '{}'::jsonb)
                """, id, id);

        var ownerEvents = records.auditForActor(id, "alice");
        assertEquals(2, ownerEvents.size());
        assertEquals("ACTION_CREATED", ownerEvents.get(0).eventType());
        assertEquals("ACTION_EXECUTING", ownerEvents.get(1).eventType());
        assertTrue(records.auditForActor(id, "bob").isEmpty());
        assertTrue(records.auditForActor(UUID.randomUUID(), "alice").isEmpty());
    }
}
