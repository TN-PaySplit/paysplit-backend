package com.paysplit.integration.brevo;

import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "paysplit.brevo")
public record BrevoProperties(
        String baseUrl,
        String apiKey,
        String senderEmail,
        String senderName,
        Map<String, Long> templates) {

    public BrevoProperties {
        templates = templates == null ? Map.of() : templates;
    }

    public BrevoProperties(String baseUrl, String apiKey, String senderEmail, String senderName) {
        this(baseUrl, apiKey, senderEmail, senderName, Map.of());
    }
}
