package com.paysplit.notification.domain;

import java.util.Map;

/**
 * Hexagonal port isolating transactional email delivery (e.g., Brevo, Resend) from domain services.
 */
public interface EmailProvider {

    record EmailMessage(
            String to,
            String subject,
            String htmlBody,
            String textBody,
            Map<String, String> tags,
            Map<String, Object> templateParams) {

        public EmailMessage {
            tags = tags == null ? Map.of() : tags;
            templateParams = templateParams == null ? Map.of() : templateParams;
        }

        public EmailMessage(
                String to,
                String subject,
                String htmlBody,
                String textBody,
                Map<String, String> tags) {
            this(to, subject, htmlBody, textBody, tags, Map.of());
        }
    }

    void send(EmailMessage message);
}
