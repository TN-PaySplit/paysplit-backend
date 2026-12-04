package com.paysplit.integration.resend;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "paysplit.resend")
public record ResendProperties(String baseUrl, String apiKey, String fromEmail) {}
