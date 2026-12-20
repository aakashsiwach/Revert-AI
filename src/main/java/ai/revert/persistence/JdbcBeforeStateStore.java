package ai.revert.persistence;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.UUID;

/** AES-GCM encrypted JSON snapshots. Set REVERT_AI_STATE_ENCRYPTION_KEY to a base64-encoded 32-byte key. */
@Repository
public class JdbcBeforeStateStore implements BeforeStateStore {
    private static final int NONCE_BYTES = 12;
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;
    private final SecureRandom random = new SecureRandom();

    public JdbcBeforeStateStore(JdbcTemplate jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    @Override @Transactional
    public String save(UUID actionRecordId, Object state) {
        try {
            byte[] nonce = new byte[NONCE_BYTES];
            random.nextBytes(nonce);
            byte[] encrypted = cipher(Cipher.ENCRYPT_MODE, nonce).doFinal(mapper.writeValueAsBytes(state));
            jdbc.update("INSERT INTO action_before_state (id, action_record_id, encrypted_payload, nonce) VALUES (?, ?, ?, ?) ON CONFLICT (action_record_id) DO NOTHING",
                    actionRecordId, actionRecordId, encrypted, nonce);
            jdbc.update("UPDATE action_record SET before_state_ref=?, status='CAPTURED', updated_at=now() WHERE id=?",
                    actionRecordId.toString(), actionRecordId);
            jdbc.update("INSERT INTO action_audit_event (action_record_id, event_type, actor, detail) VALUES (?, 'BEFORE_STATE_CAPTURED', 'system', '{}')",
                    actionRecordId);
            return actionRecordId.toString();
        } catch (Exception exception) {
            throw new IllegalStateException("Before-state encryption or persistence failed; action must not execute", exception);
        }
    }

    @Override
    public Object load(String reference) {
        UUID id = UUID.fromString(reference);
        var row = jdbc.queryForObject("SELECT encrypted_payload, nonce FROM action_before_state WHERE id=?",
                (rs, index) -> new EncryptedSnapshot(rs.getBytes("encrypted_payload"), rs.getBytes("nonce")), id);
        try {
            byte[] json = cipher(Cipher.DECRYPT_MODE, row.nonce()).doFinal(row.payload());
            return mapper.readTree(json);
        } catch (Exception exception) {
            throw new IllegalStateException("Before-state decryption failed; recovery halted", exception);
        }
    }

    private Cipher cipher(int mode, byte[] nonce) throws Exception {
        String encoded = System.getenv("REVERT_AI_STATE_ENCRYPTION_KEY");
        if (encoded == null || encoded.isBlank())
            throw new IllegalStateException("REVERT_AI_STATE_ENCRYPTION_KEY is required for durable snapshots");
        byte[] key = Base64.getDecoder().decode(encoded);
        if (key.length != 32) throw new IllegalStateException("Snapshot encryption key must decode to exactly 32 bytes");
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
        return cipher;
    }

    private record EncryptedSnapshot(byte[] payload, byte[] nonce) {}
}
