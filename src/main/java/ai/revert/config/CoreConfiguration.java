package ai.revert.config;

import ai.revert.core.ActionExecutionService;
import ai.revert.core.ActionRegistry;\nimport ai.revert.core.RecoveryService;
import ai.revert.core.spi.PolicyEngine;
import ai.revert.persistence.ActionRecordStore;
import ai.revert.persistence.BeforeStateStore;
import ai.revert.persistence.JdbcBeforeStateStore;
import ai.revert.policy.ConservativePolicyEngine;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class CoreConfiguration {
    @Bean public ActionRegistry actionRegistry() { return new ActionRegistry(); }
    @Bean public RecoveryService recoveryService(ActionRegistry registry, ActionExecutionService executions) { return new RecoveryService(registry, executions); }\n    @Bean public PolicyEngine policyEngine() { return new ConservativePolicyEngine(); }
    @Bean public BeforeStateStore beforeStateStore(JdbcBeforeStateStore store) { return store; }
    @Bean public ActionExecutionService actionExecutionService(ActionRegistry registry, PolicyEngine policy, ActionRecordStore store, BeforeStateStore snapshots) {
        return new ActionExecutionService(registry, policy, store, snapshots);
    }
}
