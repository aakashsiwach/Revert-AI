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
        return new InMemoryUserDetailsManager(User.withUsername(username).password(encoder.encode(password)).roles("API").build());
    }

    @Bean public PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(); }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return http.csrf(csrf -> csrf.disable())
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/api/v1/health", "/actuator/health").permitAll()
                        .anyRequest().authenticated())
                .httpBasic(Customizer.withDefaults())
                .build();
    }
}
