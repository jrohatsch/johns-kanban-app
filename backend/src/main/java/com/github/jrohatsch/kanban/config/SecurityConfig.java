package com.github.jrohatsch.kanban.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
            .cors(cors -> {})
            .csrf(csrf -> csrf.disable())
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(authorize -> authorize
                .requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html", "/uploads/**", "/api/tasks/stream").permitAll()
                // Attachment downloads are linked from task markdown as plain
                // browser navigations, which carry no Authorization header.
                // Attachment IDs are unguessable UUIDs, so the download URL
                // itself acts as a capability link (like public /uploads/**);
                // uploading, listing and deleting remain authenticated.
                .requestMatchers(HttpMethod.GET, "/api/tasks/*/attachments/*").permitAll()
                .requestMatchers("/api/**").authenticated()
                .anyRequest().permitAll())
            .oauth2ResourceServer(oauth2 -> oauth2.jwt(jwt -> {}));

        return http.build();
    }

    @Bean
    JwtDecoder jwtDecoder(
            @Value("${spring.security.oauth2.resourceserver.jwt.jwk-set-uri}") String jwkSetUri,
            @Value("${kanban.security.audience}") String audience) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSetUri(jwkSetUri).build();
        // No issuer check: Keycloak is reached same-origin via the frontend
        // proxy, so the issuer host depends on how the user opened the app
        // (localhost vs LAN IP vs DNS name). Signature verification against
        // this realm's JWK set already binds tokens to this realm; the
        // default validator adds the timestamp (exp/nbf) checks.
        OAuth2TokenValidator<Jwt> withAudience = new JwtClaimValidator<Object>("aud",
                claimAudience -> claimAudience != null
                        && (claimAudience instanceof String
                            ? audience.equals(claimAudience)
                            : claimAudience instanceof java.util.List
                                && ((java.util.List<?>) claimAudience).contains(audience)));
        decoder.setJwtValidator(new org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefault(), withAudience));
        return decoder;
    }
}
