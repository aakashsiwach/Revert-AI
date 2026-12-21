package ai.revert.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;

/** Single-user starter auth. Replace with OAuth/OIDC and role-based authorization before production scale. */
@Configuration
public class SecurityConfiguration {
    @Bean
    public UserDetailsService userDetailsService(Environment environment, PasswordEncoder encoder) {
        String username = environment.getProperty("REVERT_AI_API_USERNAME");
        String password = environment.getProperty("REVERT_AI_API_PASSWORD");
        if (username == null || username.isBlank() || password == null || password.length() < 16)
            throw new IllegalStateException("Set REVERT_AI_API_USERNAME and REVERT_AI_API_PASSWORD (minimum 16 characters)");
        var apiUser = User.withUsername(username).password(encoder.encode(password)).roles("API").build();
        String approverUsername = environment.getProperty("REVERT_AI_APPROVER_USERNAME");
        String approverPassword = environment.getProperty("REVERT_AI_APPROVER_PASSWORD");
        if ((approverUsername == null || approverUsername.isBlank()) && (approverPassword == null || approverPassword.isBlank()))
            return new InMemoryUserDetailsManager(apiUser);
        if (approverUsername == null || approverUsername.isBlank() || approverPassword == null || approverPassword.length() < 16)
            throw new IllegalStateException("Configure both REVERT_AI_APPROVER_USERNAME and REVERT_AI_APPROVER_PASSWORD (minimum 16 characters)");
        if (username.equals(approverUsername)) throw new IllegalStateException("API requester and approver accounts must be distinct");
        var approver = User.withUsername(approverUsername).password(encoder.encode(approverPassword)).roles("APPROVER").build();
        return new InMemoryUserDetailsManager(apiUser, approver);
    }

    @Bean public PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(); }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return http.csrf(csrf -> csrf.disable())
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/api/v1/health", "/actuator/health").permitAll()
                        .requestMatchers("/api/v1/approvals/**").hasRole("APPROVER")
                        .requestMatchers("/api/v1/actions/**").hasRole("API")
                        .anyRequest().authenticated())
                .httpBasic(Customizer.withDefaults())
                .build();
    }
}
