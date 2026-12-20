package ai.revert.persistence;

import ai.revert.core.model.*;
import com.fasterxml.jackson.databind.ObjectMapper;\nimport com.fasterxml.jackson.databind.SerializationFeature;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.TreeMap;
import java.util.UUID;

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
    public UUID create(ActionRequest request, ActionDefinition definition) {
        String fingerprint = fingerprint(request);
        jdbc.update("""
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
        if (!fingerprint.equals(canonical.fingerprint()))
            throw new IllegalStateException("Idempotency key reused with a different request payload");
        appendAudit(canonical.id(), "ACTION_CREATED", request.actor(), "{}");
        return canonical.id();
    }

    @Override @Transactional
    public void recordPolicy(UUID requestId, PolicyDecision decision, String reason, ActionStatus status) {
        jdbc.update("UPDATE action_record SET policy_decision=?, policy_reason=?, status=?, updated_at=now() WHERE id=?",
                decision.name(), reason, status.name(), requestId);
        appendAudit(requestId, "POLICY_" + decision.name(), "system", "{\"reason\":\""+escape(reason)+"\"}");
    }

    @Override @Transactional
    public void recordBeforeStateReference(UUID requestId, String reference) {
        jdbc.update("UPDATE action_record SET before_state_ref=?, status=?, updated_at=now() WHERE id=?",
                reference, ActionStatus.CAPTURED.name(), requestId);
        appendAudit(requestId, "BEFORE_STATE_CAPTURED", "system", "{\"reference\":\""+escape(reference)+"\"}");
    }

    @Override @Transactional
    public void recordOutcome(UUID requestId, ExecutionOutcome outcome) {
        jdbc.update("UPDATE action_record SET status=?, outcome_message=?, updated_at=now() WHERE id=?",
                outcome.status().name(), outcome.message(), requestId);
        appendAudit(requestId, "OUTCOME_" + outcome.status().name(), "system", "{}");
    }

    @Override
    public ExecutionOutcome outcome(UUID requestId) {
        var rows = jdbc.query("SELECT status, outcome_message, updated_at FROM action_record WHERE id=?",\n                (rs, row) -> {\n                    ActionStatus status = ActionStatus.valueOf(rs.getString("status"));\n                    if (status != ActionStatus.SUCCEEDED && status != ActionStatus.FAILED && status != ActionStatus.PARTIAL && status != ActionStatus.UNKNOWN_OUTCOME) return null;\n                    return new ExecutionOutcome(status, rs.getString("outcome_message"), java.util.Map.of(), rs.getTimestamp("updated_at").toInstant());\n                }, requestId);\n        return rows.stream().filter(java.util.Objects::nonNull).findFirst().orElse(null);\n    }\n\n    @Override @Transactional\n    public void appendAudit(UUID requestId, String eventType, String actor, String detailJson) {
        jdbc.update("INSERT INTO action_audit_event (action_record_id, event_type, actor, detail) VALUES (?, ?, ?, CAST(? AS jsonb))",
                requestId, eventType, actor, detailJson == null ? "{}" : detailJson);
    }

    private String fingerprint(ActionRequest request) {
        try {
            var canonical = new TreeMap<String, Object>();
            canonical.put("actionDefinitionId", request.actionDefinitionId());
            canonical.put("actor", request.actor());
            canonical.put("target", request.target());
            canonical.put("payload", request.payload());
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(objectMapper.writeValueAsBytes(canonical)));
        } catch (Exception exception) {
            throw new IllegalArgumentException("Unable to fingerprint action request", exception);
        }
    }

    private record StoredFingerprint(UUID id, String fingerprint) {}

    private String escape(String value) {
        return value == null ? "" : value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ");
    }
}
