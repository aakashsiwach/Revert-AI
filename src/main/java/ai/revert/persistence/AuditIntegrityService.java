package ai.revert.persistence;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

/** Verifies a per-action audit hash chain without exposing audit details to the caller. */
@Service
public class AuditIntegrityService {
    private static final String GENESIS = "0".repeat(64);
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;

    public AuditIntegrityService(JdbcTemplate jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    public Verification verify(UUID actionRecordId) {
        var events = jdbc.query("""
                SELECT id, action_record_id, event_type, actor, detail::text AS detail_text,
                       occurred_at, previous_hash, event_hash, hash_payload
                FROM action_audit_event WHERE action_record_id=? ORDER BY id ASC
                """, (rs, row) -> new Event(
                rs.getLong("id"), rs.getObject("action_record_id", UUID.class), rs.getString("event_type"),
                rs.getString("actor"), rs.getString("detail_text"),
                rs.getTimestamp("occurred_at").toInstant().truncatedTo(ChronoUnit.MICROS),
                rs.getString("previous_hash"), rs.getString("event_hash"), rs.getString("hash_payload")),
                actionRecordId);

        String previousHash = GENESIS;
        int verifiedCount = 0;
        boolean chainStarted = false;
        for (Event event : events) {
            if (event.eventHash() == null || event.hashPayload() == null || event.previousHash() == null) {
                if (chainStarted) return new Verification(false, verifiedCount, "A hash-chain event is missing integrity fields");
                continue; // legacy events written before hash-chain migration
            }
            try {
                JsonNode payload = mapper.readTree(event.hashPayload());
                if (!payload.isArray() || payload.size() != 5)
                    return new Verification(false, verifiedCount, "Audit hash payload has an invalid structure");
                JsonNode payloadDetail = mapper.readTree(payload.get(3).asText());
                JsonNode storedDetail = mapper.readTree(event.detailText());
                String occurredAt = event.occurredAt().toString();
                if (!payload.get(0).asText().equals(event.actionRecordId().toString())
                        || !payload.get(1).asText().equals(event.eventType())
                        || !payload.get(2).asText().equals(event.actor() == null ? "" : event.actor())
                        || !payloadDetail.equals(storedDetail)
                        || !payload.get(4).asText().equals(occurredAt))
                    return new Verification(false, verifiedCount, "Audit event fields do not match the signed hash payload");
                if (!event.previousHash().equals(previousHash))
                    return new Verification(false, verifiedCount, "Audit hash chain link is broken");
                String expectedHash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                        .digest((previousHash + event.hashPayload()).getBytes(StandardCharsets.UTF_8)));
                if (!MessageDigest.isEqual(expectedHash.getBytes(StandardCharsets.US_ASCII),
                        event.eventHash().getBytes(StandardCharsets.US_ASCII)))
                    return new Verification(false, verifiedCount, "Audit event hash does not match its payload");
                previousHash = event.eventHash();
                verifiedCount++;
                chainStarted = true;
            } catch (Exception exception) {
                return new Verification(false, verifiedCount, "Audit integrity verification failed: " + exception.getClass().getSimpleName());
            }
        }
        if (verifiedCount == 0) return new Verification(false, 0, "No hash-chained audit events found; legacy events are not tamper-evident");
        return new Verification(true, verifiedCount, "Hash chain verified; " + verifiedCount + " events are protected");
    }

    private record Event(long id, UUID actionRecordId, String eventType, String actor, String detailText,
                         java.time.Instant occurredAt, String previousHash, String eventHash, String hashPayload) {}
    public record Verification(boolean verified, int verifiedEventCount, String message) {}
}
