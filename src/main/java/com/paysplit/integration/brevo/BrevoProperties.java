package com.paysplit.integration.brevo;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "paysplit.brevo")
public record BrevoProperties(
        String baseUrl, String apiKey, String senderEmail, String senderName) {}
