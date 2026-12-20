package ai.revert.config;

import ai.revert.core.ActionExecutionService;
import ai.revert.core.ActionRegistry;
import ai.revert.core.spi.PolicyEngine;
import ai.revert.persistence.ActionRecordStore;
import ai.revert.policy.ConservativePolicyEngine;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class CoreConfiguration {
    @Bean public ActionRegistry actionRegistry() { return new ActionRegistry(); }
    @Bean public PolicyEngine policyEngine() { return new ConservativePolicyEngine(); }
    @Bean public ActionExecutionService actionExecutionService(ActionRegistry registry, PolicyEngine policy, ActionRecordStore store) {
        return new ActionExecutionService(registry, policy, store);
    }
}
