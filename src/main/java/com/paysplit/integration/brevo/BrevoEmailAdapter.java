package com.paysplit.integration.brevo;

import com.paysplit.notification.domain.EmailProvider.EmailMessage;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Component
public class BrevoEmailAdapter {

    private static final Logger LOG = LoggerFactory.getLogger(BrevoEmailAdapter.class);
    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {};

    private final BrevoProperties properties;
    private final JsonMapper jsonMapper;
    private final RestClient restClient;

    public BrevoEmailAdapter(BrevoProperties properties, JsonMapper jsonMapper) {
        this.properties = properties;
        this.jsonMapper = jsonMapper;
        String baseUrl = properties.baseUrl() == null || properties.baseUrl().isBlank()
                ? "https://api.brevo.com"
                : properties.baseUrl().trim();
        this.restClient = RestClient.builder().baseUrl(baseUrl).build();
    }

    public boolean isConfigured() {
        return resolveApiKey(properties.apiKey()) != null
                && properties.senderEmail() != null
                && !properties.senderEmail().isBlank();
    }

    public void send(EmailMessage message) {
        String apiKey = resolveApiKey(properties.apiKey());
        if (apiKey == null || properties.senderEmail() == null || properties.senderEmail().isBlank()) {
            throw new IllegalStateException("Brevo API key and sender email must be configured");
        }

        String senderName = properties.senderName() == null || properties.senderName().isBlank()
                ? "PaySplit"
                : properties.senderName().trim();

        Map<String, Object> sender = Map.of("name", senderName, "email", properties.senderEmail().trim());
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("sender", sender);
        payload.put("replyTo", sender);
        payload.put("to", List.of(Map.of("email", message.to())));

        Long templateId = resolveTemplateId(message.tags());
        if (templateId != null) {
            payload.put("templateId", templateId);
            if (message.subject() != null && !message.subject().isBlank()) {
                payload.put("subject", message.subject());
            }
            if (!message.templateParams().isEmpty()) {
                payload.put("params", message.templateParams());
            }
        } else {
            payload.put("subject", message.subject());
            payload.put("htmlContent", message.htmlBody());
            if (message.textBody() != null && !message.textBody().isBlank()) {
                payload.put("textContent", message.textBody());
            }
        }

        restClient
                .post()
                .uri("/v3/smtp/email")
                .header("api-key", apiKey)
                .accept(MediaType.APPLICATION_JSON)
                .contentType(MediaType.APPLICATION_JSON)
                .body(payload)
                .retrieve()
                .toBodilessEntity();

        LOG.info(
                "BREVO_EMAIL_DISPATCHED to={} templateId={} subject='{}'",
                message.to(),
                templateId != null ? templateId : "inline",
                message.subject());
    }

    Long resolveTemplateId(Map<String, String> tags) {
        if (tags == null || tags.isEmpty() || properties.templates().isEmpty()) {
            return null;
        }
        String category = tags.get("category");
        if (category == null || category.isBlank()) {
            return null;
        }
        String normalized = category.trim().toLowerCase(Locale.ROOT).replace('_', '-');
        Long id = properties.templates().get(normalized);
        if (id == null) {
            id = properties.templates().get(category.trim());
        }
        return (id != null && id > 0L) ? id : null;
    }

    String resolveApiKey(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty() || trimmed.startsWith("xkeysib-placeholder")) {
            return null;
        }
        if (trimmed.startsWith("eyJ")) {
            try {
                byte[] decoded = Base64.getDecoder().decode(trimmed);
                Map<String, Object> parsed = jsonMapper.readValue(
                        new String(decoded, StandardCharsets.UTF_8), MAP_TYPE);
                Object keyObj = parsed.get("api_key");
                if (keyObj instanceof String key && !key.isBlank()) {
                    return key.trim();
                }
            } catch (RuntimeException ex) {
                LOG.warn("Failed to decode Base64 Brevo MCP token; using raw value");
            }
        }
        return trimmed;
    }
}
