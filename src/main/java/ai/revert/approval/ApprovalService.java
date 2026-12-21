package ai.revert.approval;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/** Durable approval tracking. An approved request must be explicitly resumed by a trusted executor. */
@Service
public class ApprovalService {
    private final JdbcTemplate jdbc;

    public ApprovalService(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Transactional
    public ApprovalRequest create(UUID actionRecordId, String requestedBy, Duration ttl) {
        if (requestedBy == null || requestedBy.isBlank()) throw new IllegalArgumentException("requester required");
        if (ttl == null || ttl.isZero() || ttl.isNegative()) throw new IllegalArgumentException("approval TTL must be positive");
        UUID id = UUID.randomUUID();
        Instant expiry = Instant.now().plus(ttl);
        jdbc.update("INSERT INTO action_approval (id, action_record_id, requested_by, status, expires_at) VALUES (?, ?, ?, 'PENDING', ?)",
                id, actionRecordId, requestedBy, java.sql.Timestamp.from(expiry));
        jdbc.update("UPDATE action_record SET status='APPROVAL_PENDING', updated_at=now() WHERE id=?", actionRecordId);
        jdbc.update("INSERT INTO action_audit_event (action_record_id, event_type, actor, detail) VALUES (?, 'APPROVAL_REQUESTED', ?, CAST(? AS jsonb))",
                actionRecordId, requestedBy, "{\"approvalId\":\""+id+"\"}");
        return new ApprovalRequest(id, actionRecordId, requestedBy, ApprovalStatus.PENDING, null, null, expiry);
    }

    @Transactional
    public ApprovalRequest decide(UUID approvalId, String decisionBy, boolean approve, String reason) {
        if (decisionBy == null || decisionBy.isBlank()) throw new IllegalArgumentException("decision maker required");
        ApprovalRequest current = get(approvalId);
        if (current.status() != ApprovalStatus.PENDING) throw new IllegalStateException("Approval is no longer pending");
        if (current.requestedBy().equals(decisionBy)) throw new IllegalArgumentException("Requester cannot approve their own action");
        if (current.expiresAt().isBefore(Instant.now())) {
            jdbc.update("UPDATE action_approval SET status='EXPIRED' WHERE id=? AND status='PENDING'", approvalId);
            jdbc.update("INSERT INTO action_audit_event (action_record_id, event_type, actor, detail) VALUES (?, 'APPROVAL_EXPIRED', 'system', CAST(? AS jsonb))",
                    current.actionRecordId(), "{\"approvalId\":\""+approvalId+"\"}");
            return new ApprovalRequest(approvalId, current.actionRecordId(), current.requestedBy(),
                    ApprovalStatus.EXPIRED, null, "Approval expired", current.expiresAt());
        }
        String status = approve ? "APPROVED" : "REJECTED";
        int changed = jdbc.update("UPDATE action_approval SET status=?, decision_by=?, decision_reason=?, decided_at=now() WHERE id=? AND status='PENDING'",
                status, decisionBy, reason, approvalId);
        if (changed != 1) throw new IllegalStateException("Approval was concurrently decided");
        jdbc.update("INSERT INTO action_audit_event (action_record_id, event_type, actor, detail) VALUES (?, ?, ?, CAST(? AS jsonb))",
                current.actionRecordId(), "APPROVAL_" + status, decisionBy, "{\"approvalId\":\""+approvalId+"\",\"reason\":\""+escape(reason)+"\"}");
        return new ApprovalRequest(approvalId, current.actionRecordId(), current.requestedBy(),
                approve ? ApprovalStatus.APPROVED : ApprovalStatus.REJECTED, decisionBy, reason, current.expiresAt());
    }

    public ApprovalRequest pending(UUID actionRecordId) {
        var ids = jdbc.query(
                "SELECT id FROM action_approval WHERE action_record_id=? AND status='PENDING' ORDER BY requested_at DESC LIMIT 1",
                (rs, row) -> rs.getObject("id", UUID.class), actionRecordId);
        return ids.isEmpty() ? null : get(ids.get(0));
    }

    public ApprovalStatus latestStatus(UUID actionRecordId) {
        var statuses = jdbc.query(
                "SELECT status FROM action_approval WHERE action_record_id=? ORDER BY requested_at DESC LIMIT 1",
                (rs, row) -> ApprovalStatus.valueOf(rs.getString("status")), actionRecordId);
        return statuses.isEmpty() ? null : statuses.get(0);
    }

    public ApprovalRequest get(UUID id) {
        return jdbc.queryForObject("SELECT id, action_record_id, requested_by, status, decision_by, decision_reason, expires_at FROM action_approval WHERE id=?",
                (rs, row) -> new ApprovalRequest(rs.getObject("id", UUID.class), rs.getObject("action_record_id", UUID.class),
                        rs.getString("requested_by"), ApprovalStatus.valueOf(rs.getString("status")),
                        rs.getString("decision_by"), rs.getString("decision_reason"), rs.getTimestamp("expires_at").toInstant()), id);
    }

    private String escape(String value) {
        return value == null ? "" : value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ");
    }

    public record ApprovalRequest(UUID id, UUID actionRecordId, String requestedBy, ApprovalStatus status,
                                 String decisionBy, String reason, Instant expiresAt) {}
}
