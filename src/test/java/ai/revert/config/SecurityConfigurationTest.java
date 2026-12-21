package ai.revert.config;

import org.junit.jupiter.api.Test;
import java.time.Instant;
import java.util.List;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import static org.junit.jupiter.api.Assertions.*;

class SecurityConfigurationTest {
    @Test
    void optionalApproverAccountHasDistinctApproverRole() {
        MockEnvironment environment = new MockEnvironment()
                .withProperty("REVERT_AI_API_USERNAME", "agent-user")
                .withProperty("REVERT_AI_API_PASSWORD", "long-api-password-012345")
                .withProperty("REVERT_AI_APPROVER_USERNAME", "reviewer")
                .withProperty("REVERT_AI_APPROVER_PASSWORD", "long-approver-password-012345");
        UserDetailsService users = new SecurityConfiguration().userDetailsService(environment, new BCryptPasswordEncoder());

        assertTrue(users.loadUserByUsername("agent-user").getAuthorities().stream()
                .anyMatch(authority -> authority.getAuthority().equals("ROLE_API")));
        assertTrue(users.loadUserByUsername("reviewer").getAuthorities().stream()
                .anyMatch(authority -> authority.getAuthority().equals("ROLE_APPROVER")));
        assertThrows(org.springframework.security.core.userdetails.UsernameNotFoundException.class,
                () -> users.loadUserByUsername("unknown"));
    }

    @Test
    void requesterAndApproverMustBeDifferentAccounts() {
        MockEnvironment environment = new MockEnvironment()
                .withProperty("REVERT_AI_API_USERNAME", "same")
                .withProperty("REVERT_AI_API_PASSWORD", "long-api-password-012345")
                .withProperty("REVERT_AI_APPROVER_USERNAME", "same")
                .withProperty("REVERT_AI_APPROVER_PASSWORD", "long-approver-password-012345");

        assertThrows(IllegalStateException.class,
                () -> new SecurityConfiguration().userDetailsService(environment, new BCryptPasswordEncoder()));
    }
}