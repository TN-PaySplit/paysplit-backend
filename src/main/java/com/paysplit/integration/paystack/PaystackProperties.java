package com.paysplit.integration.paystack;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "paysplit.paystack")
public record PaystackProperties(String baseUrl, String secretKey, String preferredBank) {}
