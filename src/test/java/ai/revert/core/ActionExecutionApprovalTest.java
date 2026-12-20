package ai.revert.core;

import ai.revert.approval.ApprovalService;
import ai.revert.approval.ApprovalStatus;
import ai.revert.core.model.*;
import ai.revert.core.spi.ActionHandler;
import ai.revert.policy.ConservativePolicyEngine;
import org.junit.jupiter.api.Test;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ActionExecutionApprovalTest {
    @Test void highRiskActionExecutesOnlyAfterApprovalAndCanResumeWithSameKey() {
        UUID actionId = UUID.randomUUID();
        UUID approvalId = UUID.randomUUID();
        ApprovalService approvals = mock(ApprovalService.class);
        when(approvals.latestStatus(actionId)).thenReturn(null, ApprovalStatus.APPROVED);
        when(approvals.create(eq(actionId), eq("agent"), any()))
                .thenReturn(new ApprovalService.ApprovalRequest(approvalId, actionId, "agent",
                        ApprovalStatus.PENDING, null, null, Instant.now().plusSeconds(3600)));

        ActionRegistry registry = new ActionRegistry();
        var definition = new ActionDefinition("demo.high", "1", "high impact", RiskLevel.HIGH, Reversibility.COMPENSATABLE, false, true);
        var executions = new AtomicInteger();
        registry.register(definition, new ActionHandler() {
            public String actionDefinitionId() { return "demo.high"; }
            public Object captureBeforeState(ActionRequest request) { return null; }
            public ExecutionOutcome execute(ActionRequest request) {
                executions.incrementAndGet();
                return new ExecutionOutcome(ActionStatus.SUCCEEDED, "executed", Map.of(), null);
            }
        }, null);

        var service = new ActionExecutionService(registry, new ConservativePolicyEngine(), null, null, approvals);
        var request = new ActionRequest(actionId, "demo.high", "agent", "production-target", "approve-me", Map.of());
        assertEquals(ActionStatus.APPROVAL_PENDING, service.execute(request).status());
        assertEquals(0, executions.get());
        assertEquals(ActionStatus.SUCCEEDED, service.execute(request).status());
        assertEquals(1, executions.get());
    }
}
