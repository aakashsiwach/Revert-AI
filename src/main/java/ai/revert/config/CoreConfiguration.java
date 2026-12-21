package ai.revert.config;

import ai.revert.core.ActionExecutionService;
import ai.revert.approval.ApprovalService;
import ai.revert.core.ActionRegistry;
import ai.revert.core.RecoveryService;
import ai.revert.connectors.github.GitHubIssueLabelsHandler;
import ai.revert.connectors.postgres.PostgresDemoRecordHandler;
import org.springframework.jdbc.core.JdbcTemplate;
import ai.revert.core.model.ActionDefinition;
import ai.revert.core.model.RiskLevel;
import ai.revert.core.model.Reversibility;
import org.springframework.boot.CommandLineRunner;
import ai.revert.core.spi.PolicyEngine;
import ai.revert.persistence.ActionRecordStore;
import ai.revert.persistence.JdbcBeforeStateStore;
import ai.revert.policy.ConservativePolicyEngine;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class CoreConfiguration {
    @Bean public ActionRegistry actionRegistry() { return new ActionRegistry(); }
    @Bean public GitHubIssueLabelsHandler githubIssueLabelsHandler() { return new GitHubIssueLabelsHandler(System.getenv("REVERT_AI_GITHUB_TOKEN")); }
    @Bean public CommandLineRunner registerGitHubActions(ActionRegistry registry, GitHubIssueLabelsHandler handler) {
        return args -> registry.register(new ActionDefinition(GitHubIssueLabelsHandler.ACTION_ID, "1", "Set GitHub issue labels",
                RiskLevel.LOW, Reversibility.REVERSIBLE, true, false), handler, handler);
    }
    @Bean public PostgresDemoRecordHandler postgresDemoRecordHandler(JdbcTemplate jdbc) {
        return new PostgresDemoRecordHandler(jdbc);
    }
    @Bean public CommandLineRunner registerPostgresDemoAction(ActionRegistry registry, PostgresDemoRecordHandler handler) {
        return args -> registry.register(new ActionDefinition(PostgresDemoRecordHandler.ACTION_ID, "1",
                "Update a dedicated Revert AI demo PostgreSQL record", RiskLevel.LOW, Reversibility.REVERSIBLE, true, false),
                handler, handler);
    }
    @Bean public RecoveryService recoveryService(ActionRegistry registry, ActionExecutionService executions, ActionRecordStore store, JdbcBeforeStateStore snapshots) { return new RecoveryService(registry, executions, store, snapshots); }
    @Bean public PolicyEngine policyEngine() { return new ConservativePolicyEngine(); }
    @Bean public ActionExecutionService actionExecutionService(ActionRegistry registry, PolicyEngine policy, ActionRecordStore store, JdbcBeforeStateStore snapshots, ApprovalService approvals) {
        return new ActionExecutionService(registry, policy, store, snapshots, approvals);
    }
}
