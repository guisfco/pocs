package com.guisfco.helloworld;

import org.springaicommunity.mcp.security.server.apikey.memory.ApiKeyEntityImpl;
import org.springaicommunity.mcp.security.server.apikey.memory.InMemoryApiKeyEntityRepository;
import org.springaicommunity.mcp.security.server.config.McpApiKeyConfigurer;
import org.springaicommunity.mcp.security.server.config.McpServerOAuth2Configurer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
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
                                            @Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri}") String issuerUri,
                                            @Value("${mcp.api-keys.ci-pipeline-client}") String ciPipelineSecret,
                                            @Value("${mcp.api-keys.invoice-agent-client}") String invoiceAgentSecret) {
        return http
                .authorizeHttpRequests(auth -> auth.anyRequest().authenticated())
                .with(McpServerOAuth2Configurer.mcpServerOAuth2(), oauth2(issuerUri))
                // A caller without an OAuth token can use the API key instead
                .with(McpApiKeyConfigurer.mcpServerApiKey(), apiKeys(ciPipelineSecret, invoiceAgentSecret))
                // Callers authenticate with a header, not a cookie, so CSRF protection does not apply
                .csrf(csrf -> csrf.disable())
                .build();
    }

    private static Customizer<McpServerOAuth2Configurer> oauth2(String issuerUri) {
        return mcp -> {
            mcp.authorizationServer(issuerUri);
            // Contact the auth server when the first token arrives, not at startup
            mcp.jwtDecoder(new SupplierJwtDecoder(() -> JwtDecoders.fromIssuerLocation(issuerUri)));
            // Reject tokens that were issued for some other server
            mcp.validateAudienceClaim(true);
            // Stop web pages from calling this server. Applies to API key requests too
            mcp.allowedOrigins(List.of("http://localhost:*", "http://127.0.0.1:*"));
        };
    }

    private static Customizer<McpApiKeyConfigurer> apiKeys(String ciPipelineSecret, String invoiceAgentSecret) {
        // One key per client, so each can be revoked on its own
        var keys = List.of(
                key("ci-pipeline", ciPipelineSecret),
                key("invoice-agent", invoiceAgentSecret));
        
        return apiKey -> apiKey.apiKeyRepository(new InMemoryApiKeyEntityRepository<>(keys));
    }

    // Callers send "X-API-key: <id>.<secret>", so neither part may contain a dot
    private static ApiKeyEntityImpl key(String id, String secret) {
        return ApiKeyEntityImpl.builder().id(id).name(id).secret(secret).build();
    }
}
