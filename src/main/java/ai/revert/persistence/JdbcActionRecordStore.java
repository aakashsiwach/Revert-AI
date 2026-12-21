package ai.revert.persistence;

import ai.revert.core.model.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.TreeMap;
import java.util.UUID;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;

/** PostgreSQL-backed lifecycle store using Flyway schema and request-content idempotency checks. */
@Repository
public class JdbcActionRecordStore implements ActionRecordStore {
    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;
    public JdbcActionRecordStore(JdbcTemplate jdbc, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper.copy().enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS);
    }

    @Override @Transactional
    public ActionRecordStore.RecordCreation create(ActionRequest request, ActionDefinition definition) {
        String fingerprint = fingerprint(request);
        int inserted = jdbc.update("""
            INSERT INTO action_record
              (id, action_definition_id, action_definition_version, actor, target, idempotency_key,
               risk_level, reversibility, status, request_fingerprint)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT (action_definition_id, idempotency_key) DO NOTHING
            """,
            request.requestId(), definition.id(), definition.version(), request.actor(), request.target(),
            request.idempotencyKey(), definition.risk().name(), definition.reversibility().name(),
            ActionStatus.CREATED.name(), fingerprint);
        StoredFingerprint canonical = jdbc.queryForObject(
                "SELECT id, request_fingerprint FROM action_record WHERE action_definition_id=? AND idempotency_key=?",
                (rs, row) -> new StoredFingerprint(rs.getObject("id", UUID.class), rs.getString("request_fingerprint")),
                definition.id(), request.idempotencyKey());
        if (!fingerprint.equals(canonical.fingerprint())) throw new IdempotencyConflictException("Idempotency key reused with a different request payload");
        if (inserted == 1) appendAudit(canonical.id(), "ACTION_CREATED", request.actor(), "{}");
        return new ActionRecordStore.RecordCreation(canonical.id(), inserted == 1);
    }
    @Override @Transactional
    public void recordPolicy(UUID requestId, PolicyDecision decision, String reason, ActionStatus status) {
        ActionStatus current = status(requestId);
        ai.revert.core.ActionLifecycle.requireTransition(current, status);
        int changed = jdbc.update("UPDATE action_record SET policy_decision=?, policy_reason=?, status=?, updated_at=now() WHERE id=? AND status=?",
                decision.name(), reason, status.name(), requestId, current.name());
        if (changed != 1) throw new IllegalStateException("Action status changed concurrently while recording policy");
        appendAudit(requestId, "POLICY_" + decision.name(), "system", "{\"reason\":\""+escape(reason)+"\"}");
    }
    @Override @Transactional
    public void markExecuting(UUID requestId) {
        ActionStatus current = status(requestId);
        ai.revert.core.ActionLifecycle.requireTransition(current, ActionStatus.EXECUTING);
        int changed = jdbc.update("UPDATE action_record SET status='EXECUTING', updated_at=now() WHERE id=? AND status=?",
                requestId, current.name());
        if (changed != 1) throw new IllegalStateException("Action status changed concurrently before execution");
        appendAudit(requestId, "ACTION_EXECUTING", "system", "{}");
    }
    @Override
    public ActionRecordView findForActor(UUID recordId, String actor) {
        var rows = jdbc.query("SELECT id, action_definition_id, actor, target, status, risk_level, reversibility, created_at, outcome_message FROM action_record WHERE id=? AND actor=?",
                (rs, row) -> new ActionRecordView(rs.getObject("id", UUID.class), rs.getString("action_definition_id"),
                        rs.getString("actor"), rs.getString("target"), ActionStatus.valueOf(rs.getString("status")),
                        rs.getString("risk_level"), rs.getString("reversibility"), rs.getTimestamp("created_at").toInstant(),
                        rs.getString("outcome_message")), recordId, actor);
        return rows.isEmpty() ? null : rows.get(0);
    }
    @Override
    public boolean requestMatches(UUID recordId, ActionRequest request) {
        var fingerprints = jdbc.query("SELECT request_fingerprint FROM action_record WHERE id=?",
                (rs, row) -> rs.getString("request_fingerprint"), recordId);
        return !fingerprints.isEmpty() && fingerprints.get(0) != null
                && fingerprints.get(0).equals(fingerprint(request));
    }
    @Override
    public java.util.List<AuditEventView> auditForActor(UUID recordId, String actor) {
        return jdbc.query("""
                SELECT e.id, e.event_type, e.actor, e.detail::text AS detail_json, e.occurred_at
                FROM action_audit_event e JOIN action_record r ON r.id = e.action_record_id
                WHERE r.id = ? AND r.actor = ? ORDER BY e.id ASC
                """,
                (rs, row) -> new AuditEventView(rs.getLong("id"), rs.getString("event_type"), rs.getString("actor"),
                        rs.getString("detail_json"), rs.getTimestamp("occurred_at").toInstant()), recordId, actor);
    }
    @Override
    public ActionStatus status(UUID requestId) {
        var statuses = jdbc.query("SELECT status FROM action_record WHERE id=?",
                (rs, row) -> ActionStatus.valueOf(rs.getString("status")), requestId);
        return statuses.isEmpty() ? null : statuses.get(0);
    }
    @Override @Transactional
    public void recordBeforeStateReference(UUID requestId, String reference) {
        ActionStatus current = status(requestId);
        ai.revert.core.ActionLifecycle.requireTransition(current, ActionStatus.CAPTURED);
        int changed = jdbc.update("UPDATE action_record SET before_state_ref=?, status=?, updated_at=now() WHERE id=? AND status=?",
                reference, ActionStatus.CAPTURED.name(), requestId, current.name());
        if (changed != 1) throw new IllegalStateException("Action status changed concurrently during snapshot capture");
        appendAudit(requestId, "BEFORE_STATE_CAPTURED", "system", "{\"reference\":\""+escape(reference)+"\"}");
    }
    @Override @Transactional
    public void recordOutcome(UUID requestId, ExecutionOutcome outcome) {
        ActionStatus current = status(requestId);
        ai.revert.core.ActionLifecycle.requireTransition(current, outcome.status());
        int changed = jdbc.update("UPDATE action_record SET status=?, outcome_message=?, updated_at=now() WHERE id=? AND status=?",
                outcome.status().name(), outcome.message(), requestId, current.name());
        if (changed != 1) throw new IllegalStateException("Action status changed concurrently while persisting outcome");
        appendAudit(requestId, "OUTCOME_" + outcome.status().name(), "system", "{}");
    }
    @Override
    public ExecutionOutcome outcome(UUID requestId) {
        var rows = jdbc.query("SELECT status, outcome_message, updated_at FROM action_record WHERE id=?",
                (rs, row) -> {
                    ActionStatus status = ActionStatus.valueOf(rs.getString("status"));
                    if (status != ActionStatus.SUCCEEDED && status != ActionStatus.FAILED && status != ActionStatus.PARTIAL && status != ActionStatus.UNKNOWN_OUTCOME) return null;
                    return new ExecutionOutcome(status, rs.getString("outcome_message"), java.util.Map.of(), rs.getTimestamp("updated_at").toInstant());
                }, requestId);
        return rows.stream().filter(java.util.Objects::nonNull).findFirst().orElse(null);
    }
    @Override
    public ActionRecordStore.RecoveryOutcome recoveryOutcome(UUID recordId) {
        var rows = jdbc.query("SELECT completed, exact_restore, verified, outcome_message, recorded_at FROM action_recovery WHERE action_record_id = ?",
                (rs, row) -> new ActionRecordStore.RecoveryOutcome(rs.getBoolean("completed"), rs.getBoolean("exact_restore"),
                        rs.getBoolean("verified"), rs.getString("outcome_message"), rs.getTimestamp("recorded_at").toInstant()), recordId);
        return rows.isEmpty() ? null : rows.get(0);
    }
    @Override
    public ActionRecordStore.RecoveryOutcome recoveryOutcomeForKey(UUID recordId, String idempotencyKey) {
        var rows = jdbc.query("""
                SELECT completed, exact_restore, verified, outcome_message, recorded_at
                FROM action_recovery_idempotency WHERE action_record_id=? AND idempotency_key=?
                """,
                (rs, row) -> new ActionRecordStore.RecoveryOutcome(rs.getBoolean("completed"), rs.getBoolean("exact_restore"),
                        rs.getBoolean("verified"), rs.getString("outcome_message"), rs.getTimestamp("recorded_at").toInstant()),
                recordId, idempotencyKey);
        return rows.isEmpty() ? null : rows.get(0);
    }

    @Override @Transactional
    public void recordRecoveryOutcome(UUID recordId, ActionRecordStore.RecoveryOutcome outcome) {
        upsertRecoveryOutcome(recordId, outcome);
    }

    @Override @Transactional
    public void recordRecoveryResult(UUID recordId, ActionRecordStore.RecoveryOutcome outcome) {
        upsertRecoveryOutcome(recordId, outcome);
        insertRecoveryAttempt(recordId, outcome);
    }

    @Override @Transactional
    public void recordRecoveryResult(UUID recordId, ActionRecordStore.RecoveryOutcome outcome, String idempotencyKey) {
        upsertRecoveryOutcome(recordId, outcome);
        insertRecoveryAttempt(recordId, outcome);
        jdbc.update("""
                INSERT INTO action_recovery_idempotency
                    (action_record_id, idempotency_key, completed, exact_restore, verified, outcome_message)
                VALUES (?, ?, ?, ?, ?, ?)
                ON CONFLICT (action_record_id, idempotency_key) DO NOTHING
                """, recordId, idempotencyKey, outcome.completed(), outcome.exactRestore(), outcome.verified(), outcome.message());
    }

    private void upsertRecoveryOutcome(UUID recordId, ActionRecordStore.RecoveryOutcome outcome) {
        jdbc.update("""
                INSERT INTO action_recovery (action_record_id, completed, exact_restore, verified, outcome_message)
                VALUES (?, ?, ?, ?, ?)
                ON CONFLICT (action_record_id) DO UPDATE SET completed = EXCLUDED.completed,
                    exact_restore = EXCLUDED.exact_restore, verified = EXCLUDED.verified,
                    outcome_message = EXCLUDED.outcome_message, recorded_at = now()
                """, recordId, outcome.completed(), outcome.exactRestore(), outcome.verified(), outcome.message());
        appendAudit(recordId, outcome.completed() ? "RECOVERY_COMPLETED" : "RECOVERY_BLOCKED_OR_FAILED",
                "system", "{\"exactRestore\":" + outcome.exactRestore() + ",\"verified\":" + outcome.verified() + "}");
    }

    @Override @Transactional
    public void recordRecoveryAttempt(UUID recordId, ActionRecordStore.RecoveryOutcome outcome) {
        insertRecoveryAttempt(recordId, outcome);
    }

    private void insertRecoveryAttempt(UUID recordId, ActionRecordStore.RecoveryOutcome outcome) {
        jdbc.update("""
                INSERT INTO action_recovery_attempt
                    (action_record_id, completed, exact_restore, verified, outcome_message)
                VALUES (?, ?, ?, ?, ?)
                """, recordId, outcome.completed(), outcome.exactRestore(), outcome.verified(), outcome.message());
        appendAudit(recordId, outcome.completed() ? "RECOVERY_ATTEMPT_COMPLETED" : "RECOVERY_ATTEMPT_FAILED",
                "system", "{\"exactRestore\":" + outcome.exactRestore() + ",\"verified\":" + outcome.verified() + "}");
    }
    @Override
    public java.util.List<ActionRecordStore.RecoveryAttemptView> recoveryAttemptsForActor(UUID recordId, String actor) {
        return jdbc.query("""
                SELECT a.id, a.completed, a.exact_restore, a.verified, a.outcome_message, a.recorded_at
                FROM action_recovery_attempt a
                JOIN action_record r ON r.id = a.action_record_id
                WHERE r.id = ? AND r.actor = ?
                ORDER BY a.id ASC
                """,
                (rs, row) -> new ActionRecordStore.RecoveryAttemptView(rs.getLong("id"),
                        rs.getBoolean("completed"), rs.getBoolean("exact_restore"), rs.getBoolean("verified"),
                        rs.getString("outcome_message"), rs.getTimestamp("recorded_at").toInstant()),
                recordId, actor);
    }

    @Override @Transactional
    public boolean claimRecovery(UUID recordId, UUID lockToken, java.time.Duration lease) {
        var claimed = jdbc.query("""
                INSERT INTO action_recovery_lock (action_record_id, lock_token, lease_until)
                VALUES (?, ?, now() + (? * interval '1 second'))
                ON CONFLICT (action_record_id) DO UPDATE SET
                    lock_token = EXCLUDED.lock_token,
                    lease_until = EXCLUDED.lease_until,
                    updated_at = now()
                WHERE action_recovery_lock.lease_until < now()
                RETURNING lock_token
                """,
                (rs, row) -> rs.getObject("lock_token", UUID.class), recordId, lockToken, lease.toSeconds());
        return claimed.size() == 1 && lockToken.equals(claimed.get(0));
    }

    @Override @Transactional
    public boolean renewRecovery(UUID recordId, UUID lockToken, java.time.Duration lease) {
        return jdbc.update("""
                UPDATE action_recovery_lock
                SET lease_until = now() + (? * interval '1 second'), updated_at = now()
                WHERE action_record_id = ? AND lock_token = ? AND lease_until > now()
                """, lease.toSeconds(), recordId, lockToken) == 1;
    }

    @Override @Transactional
    public void releaseRecovery(UUID recordId, UUID lockToken) {
        jdbc.update("DELETE FROM action_recovery_lock WHERE action_record_id=? AND lock_token=?", recordId, lockToken);
    }

    @Override @Transactional
    public boolean claimExecution(UUID recordId, UUID lockToken, java.time.Duration lease) {
        var claimed = jdbc.query("""
                INSERT INTO action_execution_lock (action_record_id, lock_token, lease_until)
                VALUES (?, ?, now() + (? * interval '1 second'))
                ON CONFLICT (action_record_id) DO UPDATE SET
                    lock_token = EXCLUDED.lock_token,
                    lease_until = EXCLUDED.lease_until,
                    updated_at = now()
                WHERE action_execution_lock.lease_until < now()
                RETURNING lock_token
                """,
                (rs, row) -> rs.getObject("lock_token", UUID.class), recordId, lockToken, lease.toSeconds());
        return claimed.size() == 1 && lockToken.equals(claimed.get(0));
    }

    @Override @Transactional
    public void releaseExecution(UUID recordId, UUID lockToken) {
        jdbc.update("DELETE FROM action_execution_lock WHERE action_record_id=? AND lock_token=?", recordId, lockToken);
    }

    @Override @Transactional
    public void appendAudit(UUID requestId, String eventType, String actor, String detailJson) {
        try {
            jdbc.query("SELECT id FROM action_record WHERE id=? FOR UPDATE",
                    (rs, row) -> rs.getObject("id", UUID.class), requestId);
            var previous = jdbc.query("SELECT event_hash FROM action_audit_event WHERE action_record_id=? AND event_hash IS NOT NULL ORDER BY id DESC LIMIT 1",
                    (rs, row) -> rs.getString("event_hash"), requestId);
            String previousHash = previous.isEmpty() ? "0".repeat(64) : previous.get(0);
            String actorValue = actor == null ? "" : actor;
            String detail = detailJson == null ? "{}" : detailJson;
            String canonicalDetail = objectMapper.writeValueAsString(objectMapper.readTree(detail));
            Instant occurredAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
            String hashPayload = objectMapper.writeValueAsString(java.util.List.of(
                    requestId.toString(), eventType, actorValue, canonicalDetail, occurredAt.toString()));
            String eventHash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest((previousHash + hashPayload).getBytes(StandardCharsets.UTF_8)));
            jdbc.update("""
                    INSERT INTO action_audit_event
                        (action_record_id, event_type, actor, detail, occurred_at, previous_hash, event_hash, hash_payload)
                    VALUES (?, ?, ?, CAST(? AS jsonb), ?, ?, ?, ?)
                    """, requestId, eventType, actorValue, canonicalDetail, Timestamp.from(occurredAt),
                    previousHash, eventHash, hashPayload);
        } catch (Exception exception) {
            throw new IllegalStateException("Audit event hash-chain persistence failed", exception);
        }
    }
    private String fingerprint(ActionRequest request) {
        try {
            var canonical = new TreeMap<String, Object>();
            canonical.put("actionDefinitionId", request.actionDefinitionId()); canonical.put("actor", request.actor());
            canonical.put("target", request.target()); canonical.put("payload", request.payload());
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(objectMapper.writeValueAsBytes(canonical)));
        } catch (Exception exception) { throw new IllegalArgumentException("Unable to fingerprint action request", exception); }
    }
    private record StoredFingerprint(UUID id, String fingerprint) {}
    private String escape(String value) { return value == null ? "" : value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " "); }
}