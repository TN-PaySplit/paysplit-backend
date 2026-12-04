package com.paysplit.common.config;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "paysplit")
public record AppProperties(
        List<String> corsAllowedOrigins,
        String frontendUrl,
        String defaultCurrency,
        String defaultTimezone) {}
