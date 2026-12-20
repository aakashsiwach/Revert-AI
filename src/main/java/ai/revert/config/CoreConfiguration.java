package ai.revert.config;

import ai.revert.core.ActionExecutionService;
import ai.revert.approval.ApprovalService;
import ai.revert.core.ActionRegistry;
import ai.revert.core.RecoveryService;
import ai.revert.core.spi.PolicyEngine;
import ai.revert.persistence.ActionRecordStore;
import ai.revert.persistence.JdbcBeforeStateStore;
import ai.revert.policy.ConservativePolicyEngine;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class CoreConfiguration {
    @Bean public ActionRegistry actionRegistry() { return new ActionRegistry(); }
    @Bean public RecoveryService recoveryService(ActionRegistry registry, ActionExecutionService executions, ActionRecordStore store, JdbcBeforeStateStore snapshots) { return new RecoveryService(registry, executions, store, snapshots); }
    @Bean public PolicyEngine policyEngine() { return new ConservativePolicyEngine(); }
    @Bean public ActionExecutionService actionExecutionService(ActionRegistry registry, PolicyEngine policy, ActionRecordStore store, JdbcBeforeStateStore snapshots, ApprovalService approvals) {
        return new ActionExecutionService(registry, policy, store, snapshots, approvals);
    }
}
