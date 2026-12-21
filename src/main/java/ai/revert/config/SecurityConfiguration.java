package ai.revert.config;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoders;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.validator.JwtClaimValidator;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Supports a configured OIDC/JWT issuer for production identity or Basic auth for local starter use.
 * JWT role claims must contain API and/or APPROVER; the issuer remains responsible for tenant/user lifecycle.
 */
@Configuration
public class SecurityConfiguration {
    @Bean
    @ConditionalOnProperty(name = "REVERT_AI_JWT_ISSUER_URI", matchIfMissing = false)
    public JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(this::authoritiesFromClaims);
        return converter;
    }

    private Collection<GrantedAuthority> authoritiesFromClaims(Jwt jwt) {
        List<SimpleGrantedAuthority> authorities = new ArrayList<>();
        Object rawRoles = jwt.getClaims().get("roles");
        if (rawRoles instanceof Collection<?> roles) {
            for (Object role : roles) {
                if (role instanceof String value && List.of("API", "APPROVER").contains(value.toUpperCase(java.util.Locale.ROOT))) {
                    authorities.add(new SimpleGrantedAuthority("ROLE_" + value.toUpperCase(java.util.Locale.ROOT)));
                }
            }
        }
        Object rawGroups = jwt.getClaims().get("groups");
        if (rawGroups instanceof Collection<?> groups) {
            for (Object group : groups) {
                if (group instanceof String value && List.of("revert-ai-api", "revert-ai-approver").contains(value)) {
                    authorities.add(new SimpleGrantedAuthority(value.equals("revert-ai-api") ? "ROLE_API" : "ROLE_APPROVER"));
                }
            }
        }
        return authorities;
    }

    @Bean
    @ConditionalOnProperty(name = "REVERT_AI_JWT_ISSUER_URI", matchIfMissing = true, havingValue = "")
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

    @Bean public PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(12); }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, Environment environment) throws Exception {
        var rules = http.csrf(csrf -> csrf.disable())
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/api/v1/health", "/actuator/health").permitAll()
                        .requestMatchers("/api/v1/approvals/**").hasRole("APPROVER")
                        .requestMatchers("/api/v1/actions/**").hasRole("API")
                        .anyRequest().authenticated());
        String issuer = environment.getProperty("REVERT_AI_JWT_ISSUER_URI");
        if (issuer != null && !issuer.isBlank()) {
            String audience = environment.getProperty("REVERT_AI_JWT_AUDIENCE");
            if (audience == null || audience.isBlank()) {
                throw new IllegalStateException("REVERT_AI_JWT_AUDIENCE is required when JWT issuer authentication is enabled");
            }
            NimbusJwtDecoder decoder = (NimbusJwtDecoder) JwtDecoders.fromIssuerLocation(issuer);
            OAuth2TokenValidator<Jwt> issuerAndTime = JwtValidators.createDefaultWithIssuer(issuer);
            OAuth2TokenValidator<Jwt> audienceValidator = new JwtClaimValidator<List<String>>("aud",
                    audiences -> audiences != null && audiences.contains(audience));
            decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(issuerAndTime, audienceValidator));
            rules.oauth2ResourceServer(oauth2 -> oauth2.jwt(jwt ->
                    jwt.decoder(decoder).jwtAuthenticationConverter(jwtAuthenticationConverter())));
        } else {
            rules.httpBasic(Customizer.withDefaults());
        }
        return rules.build();
    }
}
