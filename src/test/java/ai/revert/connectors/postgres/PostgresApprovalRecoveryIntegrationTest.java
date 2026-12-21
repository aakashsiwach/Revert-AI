package ai.revert.connectors.postgres;

import ai.revert.approval.ApprovalService;
import ai.revert.core.ActionExecutionService;
import ai.revert.core.ActionRegistry;
import ai.revert.core.RecoveryService;
import ai.revert.core.model.*;
import ai.revert.policy.ConservativePolicyEngine;
import ai.revert.persistence.ActionRecordStore;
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
class PostgresApprovalRecoveryIntegrationTest {
    @Autowired JdbcTemplate jdbc;
    @Autowired ActionRecordStore records;
    @Autowired ApprovalService approvals;

    @Test
    void highRiskPostgresMutationRequiresDistinctApprovalThenRecovers() {
        UUID itemId = UUID.randomUUID();
        jdbc.update("INSERT INTO revert_ai_demo_item(id, value) VALUES (?, ?)", itemId, "initial");
        var handler = new PostgresDemoRecordHandler(jdbc);
        ActionRegistry registry = new ActionRegistry();
        registry.register(new ActionDefinition(PostgresDemoRecordHandler.ACTION_ID, "approval-test-v1",
                "Approval-gated PostgreSQL sample write", RiskLevel.HIGH, Reversibility.REVERSIBLE, true, true),
                handler, handler);
        ActionRequest request = new ActionRequest(UUID.randomUUID(), PostgresDemoRecordHandler.ACTION_ID, "agent",
                "demo-item:" + itemId, "approval-recovery-" + UUID.randomUUID(),
                Map.of("itemId", itemId.toString(), "value", "approved-change"));
        ActionExecutionService executions = new ActionExecutionService(registry, new ConservativePolicyEngine(),
                records, null, approvals);
        RecoveryService recovery = new RecoveryService(registry, executions, records);

        var pending = executions.execute(request);
        UUID approvalId = UUID.fromString((String) pending.evidence().get("approvalId"));
        assertEquals(ActionStatus.APPROVAL_PENDING, pending.status());
        assertThrows(IllegalArgumentException.class,
                () -> approvals.decide(approvalId, "agent", true, "self approval"));
        approvals.decide(approvalId, "reviewer", true, "reviewed");
        var executed = executions.execute(request);
        var recovered = recovery.recover(request);

        assertEquals(ActionStatus.SUCCEEDED, executed.status());
        assertTrue(recovered.completed());
        assertTrue(recovered.verified());
        assertEquals("initial", jdbc.queryForObject("SELECT value FROM revert_ai_demo_item WHERE id=?", String.class, itemId));
    }
}