package ai.revert.connectors.postgres;

import ai.revert.core.ActionExecutionService;
import ai.revert.core.ActionRegistry;
import ai.revert.core.RecoveryService;
import ai.revert.core.model.ActionRequest;
import ai.revert.persistence.ActionRecordStore;
import ai.revert.persistence.BeforeStateStore;
import ai.revert.persistence.AuditIntegrityService;
import com.fasterxml.jackson.databind.JsonNode;
import ai.revert.policy.ConservativePolicyEngine;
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
class PostgresRecoveryLifecycleIntegrationTest {
    @Autowired JdbcTemplate jdbc;
    @Autowired ActionRegistry registry;
    @Autowired ActionRecordStore records;
    @Autowired BeforeStateStore beforeStates;
    @Autowired AuditIntegrityService auditIntegrity;

    @Test
    void registeredPostgresActionExecutesPreviewsRecoversAndPersistsVerifiedHistory() {
        UUID itemId = UUID.randomUUID();
        UUID requestId = UUID.randomUUID();
        jdbc.update("INSERT INTO revert_ai_demo_item(id, value) VALUES (?, ?)", itemId, "original");
        ActionRequest request = new ActionRequest(requestId, PostgresDemoRecordHandler.ACTION_ID, "integration-user",
                "demo-item:" + itemId, "integration-" + requestId, Map.of("itemId", itemId.toString(), "value", "changed"));
        ActionExecutionService executions = new ActionExecutionService(registry, new ConservativePolicyEngine(), records);
        RecoveryService recovery = new RecoveryService(registry, executions, records);

        var executed = executions.execute(request);
        UUID duplicateRequestId = UUID.randomUUID();
        var duplicate = new ActionRequest(duplicateRequestId, request.actionDefinitionId(), request.actor(), request.target(),
                request.idempotencyKey(), request.payload());
        assertEquals(executed.status(), executions.execute(duplicate).status());
        assertEquals(requestId, executions.recordId(duplicateRequestId), "duplicate key maps to canonical receipt");
        ActionExecutionService restartedExecutions = new ActionExecutionService(registry, new ConservativePolicyEngine(), records);
        UUID replayRequestId = UUID.randomUUID();
        var replay = new ActionRequest(replayRequestId, request.actionDefinitionId(), request.actor(), request.target(),
                request.idempotencyKey(), request.payload());
        assertEquals(executed.status(), restartedExecutions.execute(replay).status());
        assertEquals(requestId, restartedExecutions.recordId(replayRequestId), "durable replay maps to canonical receipt");
        var reusedKeyWithChangedPayload = new ActionRequest(UUID.randomUUID(), request.actionDefinitionId(), request.actor(),
                request.target(), request.idempotencyKey(), Map.of("itemId", itemId.toString(), "value", "different"));
        assertThrows(IllegalStateException.class, () -> executions.execute(reusedKeyWithChangedPayload));
        assertThrows(ai.revert.persistence.IdempotencyConflictException.class,
                () -> records.create(reusedKeyWithChangedPayload, registry.definition(request.actionDefinitionId())));
        assertTrue(records.requestMatches(requestId, request));
        var forged = new ActionRequest(requestId, request.actionDefinitionId(), request.actor(), request.target(),
                request.idempotencyKey(), Map.of("itemId", itemId.toString(), "value", "different"));
        assertFalse(records.requestMatches(requestId, forged));
        var preview = recovery.preview(request);
        String recoveryKey = "recover-once-" + requestId;
        var recovered = recovery.recover(request, recoveryKey);
        var replayedRecovery = recovery.recover(request, recoveryKey);
        var status = recovery.recoveryStatus(requestId, "integration-user");
        var attempts = recovery.recoveryAttempts(requestId, "integration-user");
        String current = jdbc.queryForObject("SELECT value FROM revert_ai_demo_item WHERE id=?", String.class, itemId);

        assertEquals("SUCCEEDED", executed.status().name());
        assertTrue(preview.eligible());

        assertTrue(recovered.completed());
        assertTrue(recovered.exactRestore());
        assertTrue(recovered.verified());
        assertTrue(replayedRecovery.completed());
        assertNotNull(status);
        assertTrue(status.verified());
        assertEquals(1, attempts.size());
        assertTrue(attempts.get(0).verified());
        assertEquals("original", current);
        var auditCheck = auditIntegrity.verify(requestId);
        assertTrue(auditCheck.verified(), auditCheck.message());
        jdbc.update("UPDATE action_audit_event SET detail=?::jsonb WHERE id=(SELECT MIN(id) FROM action_audit_event WHERE action_record_id=? AND event_hash IS NOT NULL)", "{\"tampered\":true}", requestId);
        assertFalse(auditIntegrity.verify(requestId).verified());
    }
    @Test
    void encryptedSnapshotPersistsKeyIdAndCanBeReadBack() {
        UUID recordId = UUID.randomUUID();
        ActionRequest request = new ActionRequest(recordId, PostgresDemoRecordHandler.ACTION_ID, "snapshot-test-user",
                "demo-item:snapshot", "snapshot-key-" + recordId,
                Map.of("itemId", UUID.randomUUID().toString(), "value", "next"));
        records.create(request, registry.definition(request.actionDefinitionId()));
        beforeStates.save(recordId, Map.of("before", "captured-value"));

        JsonNode restored = (JsonNode) beforeStates.load(recordId.toString());
        String keyId = jdbc.queryForObject(
                "SELECT encryption_key_id FROM action_before_state WHERE action_record_id=?", String.class, recordId);

        assertEquals("captured-value", restored.get("before").asText());
        assertEquals("ci-key", keyId);

        UUID otherRecordId = UUID.randomUUID();
        ActionRequest otherRequest = new ActionRequest(otherRecordId, PostgresDemoRecordHandler.ACTION_ID, "snapshot-test-user",
                "demo-item:other-snapshot", "snapshot-key-" + otherRecordId,
                Map.of("itemId", UUID.randomUUID().toString(), "value", "next"));
        records.create(otherRequest, registry.definition(otherRequest.actionDefinitionId()));
        beforeStates.save(otherRecordId, Map.of("before", "other-value"));
        jdbc.update("""
                UPDATE action_before_state
                SET encrypted_payload=(SELECT encrypted_payload FROM action_before_state WHERE action_record_id=?),
                    nonce=(SELECT nonce FROM action_before_state WHERE action_record_id=?),
                    encryption_key_id=(SELECT encryption_key_id FROM action_before_state WHERE action_record_id=?)
                WHERE action_record_id=?
                """, recordId, recordId, recordId, otherRecordId);
        RuntimeException swappedSnapshotFailure = assertThrows(RuntimeException.class, () -> beforeStates.load(otherRecordId.toString()));\n        assertTrue(swappedSnapshotFailure.getMessage().contains(\"Before-state decryption failed\"));
    }

    @Test
    void recoveryLeaseCanBeRenewedOnlyByCurrentOwnerToken() {
        UUID recordId = UUID.randomUUID();
        ActionRequest request = new ActionRequest(recordId, PostgresDemoRecordHandler.ACTION_ID, "lease-test-user",
                "demo-item:lease", "lease-key-" + recordId,
                Map.of("itemId", UUID.randomUUID().toString(), "value", "next"));
        records.create(request, registry.definition(request.actionDefinitionId()));
        UUID ownerToken = UUID.randomUUID();

        assertTrue(records.claimRecovery(recordId, ownerToken, java.time.Duration.ofMinutes(1)));
        assertTrue(records.renewRecovery(recordId, ownerToken, java.time.Duration.ofMinutes(2)));
        assertFalse(records.renewRecovery(recordId, UUID.randomUUID(), java.time.Duration.ofMinutes(2)));
        records.releaseRecovery(recordId, ownerToken);
    }

}
