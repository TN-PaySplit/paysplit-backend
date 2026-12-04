package com.paysplit.notification.domain;

import java.util.Map;

/**
 * Hexagonal port isolating transactional email delivery (e.g., Resend) from domain services.
 */
public interface EmailProvider {

    record EmailMessage(
            String to, String subject, String htmlBody, String textBody, Map<String, String> tags) {}

    void send(EmailMessage message);
}
