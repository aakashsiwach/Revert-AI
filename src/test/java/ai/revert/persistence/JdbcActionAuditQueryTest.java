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
    @Test void recoveryOutcomeIsDurableAndAddsAnAuditEvent() {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO action_record
                  (id, action_definition_id, action_definition_version, actor, target, idempotency_key,
                   risk_level, reversibility, status)
                VALUES (?, 'test.recovery', '1', 'alice', 'resource', ?, 'LOW', 'REVERSIBLE', 'SUCCEEDED')
                """, id, "recovery-" + id);

        records.recordRecoveryOutcome(id, new ActionRecordStore.RecoveryOutcome(true, true,
                "exact restore verified", java.time.Instant.now()));

        var recovered = records.recoveryOutcome(id);
        assertNotNull(recovered);
        assertTrue(recovered.completed());
        assertTrue(recovered.exactRestore());
        assertEquals("exact restore verified", recovered.message());
        assertTrue(records.auditForActor(id, "alice").stream()
                .anyMatch(event -> event.eventType().equals("RECOVERY_COMPLETED")));
    }

    @Test void recoveryOutcomeIsAbsentUntilRecoveryWasAttempted() {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO action_record
                  (id, action_definition_id, action_definition_version, actor, target, idempotency_key,
                   risk_level, reversibility, status)
                VALUES (?, 'test.no-recovery', '1', 'alice', 'resource', ?, 'LOW', 'REVERSIBLE', 'SUCCEEDED')
                """, id, "no-recovery-" + id);
        assertNull(records.recoveryOutcome(id));
    }

    @Test void recoveryAttemptHistoryIsAppendOnlyAndAudited() {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO action_record
                  (id, action_definition_id, action_definition_version, actor, target, idempotency_key,
                   risk_level, reversibility, status)
                VALUES (?, 'test.recovery-attempt', '1', 'alice', 'resource', ?, 'LOW', 'REVERSIBLE', 'SUCCEEDED')
                """, id, "recovery-attempt-" + id);

        records.recordRecoveryAttempt(id, new ActionRecordStore.RecoveryOutcome(false, false, false,
                "temporary failure", java.time.Instant.now()));
        records.recordRecoveryAttempt(id, new ActionRecordStore.RecoveryOutcome(true, true, true,
                "restored and verified", java.time.Instant.now()));

        Integer attempts = jdbc.queryForObject(
                "SELECT count(*) FROM action_recovery_attempt WHERE action_record_id=?", Integer.class, id);
        assertEquals(2, attempts);
        var audit = records.auditForActor(id, "alice");
        assertTrue(audit.stream().anyMatch(event -> event.eventType().equals("RECOVERY_ATTEMPT_FAILED")));
        assertTrue(audit.stream().anyMatch(event -> event.eventType().equals("RECOVERY_ATTEMPT_COMPLETED")));
        var attemptsForOwner = records.recoveryAttemptsForActor(id, "alice");
        assertEquals(2, attemptsForOwner.size());
        assertEquals("temporary failure", attemptsForOwner.get(0).message());
        assertTrue(attemptsForOwner.get(1).verified());
        assertTrue(records.recoveryAttemptsForActor(id, "bob").isEmpty());
    }

    @Test void recoveryLeaseAllowsOneWorkerAndTokenOwnerReleaseOnly() {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO action_record
                  (id, action_definition_id, action_definition_version, actor, target, idempotency_key,
                   risk_level, reversibility, status)
                VALUES (?, 'test.recovery-lock', '1', 'alice', 'resource', ?, 'LOW', 'REVERSIBLE', 'SUCCEEDED')
                """, id, "recovery-lock-" + id);
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();

        assertTrue(records.claimRecovery(id, first, java.time.Duration.ofMinutes(5)));
        assertFalse(records.claimRecovery(id, second, java.time.Duration.ofMinutes(5)));
        records.releaseRecovery(id, second);
        assertFalse(records.claimRecovery(id, second, java.time.Duration.ofMinutes(5)));
        records.releaseRecovery(id, first);
        assertTrue(records.claimRecovery(id, second, java.time.Duration.ofMinutes(5)));
    }

    @Test void executionLeasePreventsDuplicateMutationWorkers() {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO action_record
                  (id, action_definition_id, action_definition_version, actor, target, idempotency_key,
                   risk_level, reversibility, status)
                VALUES (?, 'test.execution-lock', '1', 'alice', 'resource', ?, 'LOW', 'REVERSIBLE', 'CREATED')
                """, id, "execution-lock-" + id);
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();

        assertTrue(records.claimExecution(id, first, java.time.Duration.ofMinutes(5)));
        assertFalse(records.claimExecution(id, second, java.time.Duration.ofMinutes(5)));
        records.releaseExecution(id, second);
        assertFalse(records.claimExecution(id, second, java.time.Duration.ofMinutes(5)));
        records.releaseExecution(id, first);
        assertTrue(records.claimExecution(id, second, java.time.Duration.ofMinutes(5)));
    }

    @Test void terminalActionRecordCannotBeReopenedByPolicyWrite() {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO action_record
                  (id, action_definition_id, action_definition_version, actor, target, idempotency_key,
                   risk_level, reversibility, status)
                VALUES (?, 'test.terminal', '1', 'alice', 'resource', ?, 'LOW', 'REVERSIBLE', 'SUCCEEDED')
                """, id, "terminal-" + id);

        assertThrows(org.springframework.dao.DataAccessException.class,
                () -> records.recordPolicy(id, ai.revert.core.model.PolicyDecision.ALLOW,
                        "should not reopen", ai.revert.core.model.ActionStatus.POLICY_CHECKED));
        assertEquals(ai.revert.core.model.ActionStatus.SUCCEEDED, records.status(id));
    }

    @Test void recoveryResultAndAttemptAreWrittenTogetherThroughStoreContract() {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO action_record
                  (id, action_definition_id, action_definition_version, actor, target, idempotency_key,
                   risk_level, reversibility, status)
                VALUES (?, 'test.recovery-result', '1', 'alice', 'resource', ?, 'LOW', 'REVERSIBLE', 'SUCCEEDED')
                """, id, "recovery-result-" + id);
        records.recordRecoveryResult(id, new ActionRecordStore.RecoveryOutcome(true, true, true,
                "restored and checked", java.time.Instant.now()));

        var latest = records.recoveryOutcome(id);
        var attempts = records.recoveryAttemptsForActor(id, "alice");
        var audit = records.auditForActor(id, "alice");

        assertTrue(latest.completed());
        assertTrue(latest.verified());
        assertEquals(1, attempts.size());
        assertTrue(attempts.get(0).verified());
        assertTrue(audit.stream().anyMatch(event -> event.eventType().equals("RECOVERY_COMPLETED")));
        assertTrue(audit.stream().anyMatch(event -> event.eventType().equals("RECOVERY_ATTEMPT_COMPLETED")));
    }

}
