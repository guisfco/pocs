package com.guisfco.helloworld;

import org.springaicommunity.mcp.security.server.config.McpServerOAuth2Configurer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.oauth2.jwt.JwtDecoders;
import org.springframework.security.oauth2.jwt.SupplierJwtDecoder;
import org.springframework.security.web.SecurityFilterChain;

import java.util.List;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http,
                                            @Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri}") String issuerUri) {
        return http
                .authorizeHttpRequests(auth -> auth.anyRequest().authenticated())
                .with(McpServerOAuth2Configurer.mcpServerOAuth2(), mcp -> {
                    mcp.authorizationServer(issuerUri);
                    // Contact the auth server when the first token arrives, not at startup
                    mcp.jwtDecoder(new SupplierJwtDecoder(() -> JwtDecoders.fromIssuerLocation(issuerUri)));
                    // Reject tokens that were issued for some other server
                    mcp.validateAudienceClaim(true);
                    // Stop web pages from calling this server
                    mcp.allowedOrigins(List.of("http://localhost:*", "http://127.0.0.1:*"));
                })
                // Callers authenticate with a token, not a cookie, so CSRF protection does not apply
                .csrf(csrf -> csrf.disable())
                .build();
    }
}
