package com.paysplit.auth.application;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "paysplit.seed-admin")
public record SeedAdminProperties(
        boolean enabled, String email, String password, String firstName, String lastName) {}
