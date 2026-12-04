package com.paysplit.integration.dojah;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "paysplit.dojah")
public record DojahProperties(
        String baseUrl, String appId, String secretKey, String webhookSecret) {}
