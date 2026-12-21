package ai.revert.persistence;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.nio.charset.StandardCharsets;

/**
 * AES-GCM encrypted JSON snapshots with key IDs to support controlled key rotation.
 * Current key: REVERT_AI_STATE_ENCRYPTION_KEY + REVERT_AI_STATE_ENCRYPTION_KEY_ID.
 * Decryption key ring: REVERT_AI_STATE_ENCRYPTION_KEYS=old-id:base64-key,older-id:base64-key.
 */
@Repository
public class JdbcBeforeStateStore implements BeforeStateStore {
    private static final int NONCE_BYTES = 12;
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;
    private final Environment environment;\n    private final ActionRecordStore records;
    private final SecureRandom random = new SecureRandom();

    public JdbcBeforeStateStore(JdbcTemplate jdbc, ObjectMapper mapper, Environment environment, ActionRecordStore records) {
        this.jdbc = jdbc;
        this.mapper = mapper;
        this.environment = environment;\n        this.records = records;
    }

    @Override @Transactional
    public String save(UUID actionRecordId, Object state) {
        try {
            String currentKeyId = currentKeyId();
            byte[] nonce = new byte[NONCE_BYTES];
            random.nextBytes(nonce);
            byte[] encrypted = cipher(Cipher.ENCRYPT_MODE, nonce, keyForId(currentKeyId), actionRecordId.toString()).doFinal(mapper.writeValueAsBytes(state));
            jdbc.update("INSERT INTO action_before_state (id, action_record_id, encrypted_payload, nonce, encryption_key_id) VALUES (?, ?, ?, ?, ?) ON CONFLICT (action_record_id) DO NOTHING",
                    actionRecordId, actionRecordId, encrypted, nonce, currentKeyId);
            jdbc.update("UPDATE action_record SET before_state_ref=?, status='CAPTURED', updated_at=now() WHERE id=?",
                    actionRecordId.toString(), actionRecordId);
            records.appendAudit(actionRecordId, "BEFORE_STATE_CAPTURED", "system", "{}");
            return actionRecordId.toString();
        } catch (Exception exception) {
            throw new IllegalStateException("Before-state encryption or persistence failed; action must not execute", exception);
        }
    }

    @Override
    public Object load(String reference) {
        UUID id = UUID.fromString(reference);
        var row = jdbc.queryForObject("SELECT encrypted_payload, nonce, encryption_key_id FROM action_before_state WHERE id=?",
                (rs, index) -> new EncryptedSnapshot(rs.getBytes("encrypted_payload"), rs.getBytes("nonce"), rs.getString("encryption_key_id")), id);
        try {
            byte[] json = cipher(Cipher.DECRYPT_MODE, row.nonce(), keyForId(row.keyId()), id.toString()).doFinal(row.payload());
            return mapper.readTree(json);
        } catch (Exception exception) {
            throw new IllegalStateException("Before-state decryption failed; recovery halted", exception);
        }
    }

    private String currentKeyId() {
        String id = environment.getProperty("REVERT_AI_STATE_ENCRYPTION_KEY_ID", "primary");
        if (!id.matches("[A-Za-z0-9_-]{1,64}")) throw new IllegalStateException("Snapshot encryption key ID must be 1-64 safe characters");
        return id;
    }

    private byte[] keyForId(String keyId) {
        Map<String, byte[]> keys = new HashMap<>();
        String currentId = currentKeyId();
        String currentEncoded = environment.getProperty("REVERT_AI_STATE_ENCRYPTION_KEY");
        if (currentEncoded != null && !currentEncoded.isBlank()) keys.put(currentId, decodeKey(currentEncoded));
        String previous = environment.getProperty("REVERT_AI_STATE_ENCRYPTION_KEYS", "");
        for (String entry : previous.split(",")) {
            if (entry.isBlank()) continue;
            int separator = entry.indexOf(':');
            if (separator <= 0 || separator == entry.length() - 1)
                throw new IllegalStateException("Previous snapshot keys must use key-id:base64 format");
            String id = entry.substring(0, separator).trim();
            if (!id.matches("[A-Za-z0-9_-]{1,64}")) throw new IllegalStateException("Invalid previous snapshot key ID");
            if (keys.putIfAbsent(id, decodeKey(entry.substring(separator + 1).trim())) != null)
                throw new IllegalStateException("Duplicate snapshot encryption key ID: " + id);
        }
        byte[] key = keys.get(keyId);
        if (key == null) throw new IllegalStateException("Snapshot encryption key ID is unavailable: " + keyId);
        return key;
    }

    private byte[] decodeKey(String encoded) {
        byte[] key = Base64.getDecoder().decode(encoded);
        if (key.length != 32) throw new IllegalStateException("Snapshot encryption keys must decode to exactly 32 bytes");
        return key;
    }

    private Cipher cipher(int mode, byte[] nonce, byte[] key, String associatedData) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
        cipher.updateAAD(associatedData.getBytes(StandardCharsets.UTF_8));
        return cipher;
    }

    private record EncryptedSnapshot(byte[] payload, byte[] nonce, String keyId) {}
}
