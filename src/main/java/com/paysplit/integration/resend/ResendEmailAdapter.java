package com.paysplit.integration.resend;

import com.paysplit.notification.domain.EmailProvider;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class ResendEmailAdapter implements EmailProvider {

    private static final Logger LOG = LoggerFactory.getLogger(ResendEmailAdapter.class);

    private final ResendProperties properties;
    private final RestClient restClient;

    public ResendEmailAdapter(ResendProperties properties) {
        this.properties = properties;
        String baseUrl = properties.baseUrl() == null || properties.baseUrl().isBlank()
                ? "https://api.resend.com"
                : properties.baseUrl();
        this.restClient = RestClient.builder().baseUrl(baseUrl).build();
    }

    @Override
    public void send(EmailMessage message) {
        if (!isConfigured()) {
            String devCode = message.tags() != null ? message.tags().getOrDefault("devOtp", "") : "";
            LOG.info(
                    "DEV_EMAIL_DISPATCH to={} subject='{}' devOtp={}",
                    message.to(),
                    message.subject(),
                    devCode);
            return;
        }

        Map<String, Object> payload = Map.of(
                "from", properties.fromEmail(),
                "to", List.of(message.to()),
                "subject", message.subject(),
                "html", message.htmlBody(),
                "text", message.textBody());

        restClient
                .post()
                .uri("/emails")
                .header("Authorization", "Bearer " + properties.apiKey())
                .contentType(MediaType.APPLICATION_JSON)
                .body(payload)
                .retrieve()
                .toBodilessEntity();
    }

    public boolean isConfigured() {
        String apiKey = properties.apiKey();
        return apiKey != null && !apiKey.isBlank() && !apiKey.startsWith("re_placeholder");
    }
}
