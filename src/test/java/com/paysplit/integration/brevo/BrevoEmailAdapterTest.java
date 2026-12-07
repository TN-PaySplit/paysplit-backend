package com.paysplit.integration.brevo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.paysplit.integration.email.RoutingEmailProvider;
import com.paysplit.integration.resend.ResendEmailAdapter;
import com.paysplit.notification.application.PaySplitEmailTemplates;
import com.paysplit.notification.domain.EmailProvider.EmailMessage;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

class BrevoEmailAdapterTest {

    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();
    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {};

    @Test
    void decodesBase64McpTokenAndSendsBrevoSmtpPayload() throws Exception {
        String encodedToken = Base64.getEncoder().encodeToString(
                "{\"api_key\":\"xkeysib-test-secret-123\"}".getBytes(StandardCharsets.UTF_8));

        AtomicReference<String> receivedPath = new AtomicReference<>();
        AtomicReference<String> receivedApiKey = new AtomicReference<>();
        AtomicReference<Map<String, Object>> receivedBody = new AtomicReference<>();

        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v3/smtp/email", exchange -> {
            receivedPath.set(exchange.getRequestURI().getPath());
            receivedApiKey.set(exchange.getRequestHeaders().getFirst("api-key"));
            byte[] bytes = exchange.getRequestBody().readAllBytes();
            receivedBody.set(JSON_MAPPER.readValue(new String(bytes, StandardCharsets.UTF_8), MAP_TYPE));
            byte[] response = "{\"messageId\":\"<test@brevo>\"}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(201, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });
        server.start();

        try {
            String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
            BrevoEmailAdapter adapter = new BrevoEmailAdapter(
                    new BrevoProperties(baseUrl, encodedToken, "sender@example.com", "PaySplit", Map.of()),
                    JSON_MAPPER);

            assertThat(adapter.isConfigured()).isTrue();
            adapter.send(new EmailMessage(
                    "reviewer@example.com",
                    "Verify your email",
                    "<p>Your code is <strong>123456</strong></p>",
                    "Your code is 123456",
                    Map.of("category", "verification")));

            assertThat(receivedPath.get()).isEqualTo("/v3/smtp/email");
            assertThat(receivedApiKey.get()).isEqualTo("xkeysib-test-secret-123");
            assertThat(receivedBody.get()).containsEntry("subject", "Verify your email");
            assertThat(receivedBody.get()).containsEntry(
                    "htmlContent", "<p>Your code is <strong>123456</strong></p>");
            assertThat(receivedBody.get()).containsEntry("textContent", "Your code is 123456");
            @SuppressWarnings("unchecked")
            Map<String, Object> sender = (Map<String, Object>) receivedBody.get().get("sender");
            assertThat(sender).containsEntry("email", "sender@example.com");
            assertThat(sender).containsEntry("name", "PaySplit");
        } finally {
            server.stop(0);
        }
    }

    @Test
    void isConfiguredRequiresValidKeyAndSenderEmail() throws IOException {
        BrevoEmailAdapter missingSender = new BrevoEmailAdapter(
                new BrevoProperties("https://api.brevo.com", "xkeysib-valid-key", "", "PaySplit", Map.of()),
                JSON_MAPPER);
        BrevoEmailAdapter placeholderKey = new BrevoEmailAdapter(
                new BrevoProperties(
                        "https://api.brevo.com",
                        "xkeysib-placeholder_brevo_key",
                        "sender@example.com",
                        "PaySplit",
                        Map.of()),
                JSON_MAPPER);
        BrevoEmailAdapter rawValid = new BrevoEmailAdapter(
                new BrevoProperties(
                        "https://api.brevo.com",
                        "xkeysib-live-raw-key",
                        "sender@example.com",
                        "PaySplit",
                        Map.of()),
                JSON_MAPPER);

        assertThat(missingSender.isConfigured()).isFalse();
        assertThat(placeholderKey.isConfigured()).isFalse();
        assertThat(rawValid.isConfigured()).isTrue();
    }

    @Test
    void routingProviderPrefersBrevoThenResendThenDevLog() {
        BrevoEmailAdapter brevo = mock(BrevoEmailAdapter.class);
        ResendEmailAdapter resend = mock(ResendEmailAdapter.class);
        RoutingEmailProvider router = new RoutingEmailProvider(brevo, resend);
        EmailMessage msg = new EmailMessage("user@example.com", "Hello", "<p>Hi</p>", "Hi", Map.of());

        when(brevo.isConfigured()).thenReturn(true);
        when(resend.isConfigured()).thenReturn(true);
        router.send(msg);
        verify(brevo).send(msg);
        verify(resend, never()).send(msg);

        when(brevo.isConfigured()).thenReturn(false);
        router.send(msg);
        verify(resend).send(msg);

        when(resend.isConfigured()).thenReturn(false);
        router.send(msg);
    }

    @Test
    void sendsBrevoTemplateIdAndParamsWhenCategoryTemplateIsConfigured() throws Exception {
        AtomicReference<Map<String, Object>> receivedBody = new AtomicReference<>();

        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v3/smtp/email", exchange -> {
            byte[] bytes = exchange.getRequestBody().readAllBytes();
            receivedBody.set(JSON_MAPPER.readValue(new String(bytes, StandardCharsets.UTF_8), MAP_TYPE));
            byte[] response = "{\"messageId\":\"<tpl@brevo>\"}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(201, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });
        server.start();

        try {
            String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
            BrevoEmailAdapter adapter = new BrevoEmailAdapter(
                    new BrevoProperties(
                            baseUrl,
                            "xkeysib-live-raw-key",
                            "sender@example.com",
                            "PaySplit",
                            Map.of("email-verification", 1L)),
                    JSON_MAPPER);

            adapter.send(new EmailMessage(
                    "ada@example.com",
                    "Verify your PaySplit email address",
                    "<p>Fallback</p>",
                    "Fallback",
                    Map.of("category", "email_verification"),
                    Map.of("firstName", "Ada", "otp", "654321", "expiresMinutes", 15)));

            assertThat(receivedBody.get()).containsEntry("templateId", 1);
            assertThat(receivedBody.get()).doesNotContainKey("htmlContent");
            assertThat(receivedBody.get()).doesNotContainKey("textContent");
            @SuppressWarnings("unchecked")
            Map<String, Object> replyTo = (Map<String, Object>) receivedBody.get().get("replyTo");
            assertThat(replyTo).containsEntry("email", "sender@example.com");
            assertThat(replyTo).containsEntry("name", "PaySplit");
            @SuppressWarnings("unchecked")
            Map<String, Object> params = (Map<String, Object>) receivedBody.get().get("params");
            assertThat(params).containsEntry("firstName", "Ada");
            assertThat(params).containsEntry("otp", "654321");
            assertThat(params).containsEntry("expiresMinutes", 15);
        } finally {
            server.stop(0);
        }
    }

    @Test
    void paysplitEmailTemplatesRenderBrandedMarkupAndEscapeHtml() {
        String html = PaySplitEmailTemplates.emailVerification(
                "<script>Ada</script>", "123456", 15, "https://my-paysplit.vercel.app/");

        assertThat(html).contains("#0F172A");
        assertThat(html).contains("#33A7F5");
        assertThat(html).contains("123456");
        assertThat(html).contains("&lt;script&gt;Ada&lt;/script&gt;");
        assertThat(html).doesNotContain("<script>");
        assertThat(html).doesNotContain("<a href=");
        assertThat(html).doesNotContain("vercel.app");
        assertThat(html.length()).isLessThan(1200);
    }

    @Test
    void bindsBrevoPropertiesViaSpringConfigurationProperties() {
        new ApplicationContextRunner()
                .withUserConfiguration(BrevoPropertiesConfig.class)
                .withPropertyValues(
                        "paysplit.brevo.base-url=https://api.brevo.com",
                        "paysplit.brevo.api-key=xkeysib-test",
                        "paysplit.brevo.sender-email=sender@example.com",
                        "paysplit.brevo.sender-name=PaySplit",
                        "paysplit.brevo.templates.email-verification=1")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    BrevoProperties props = context.getBean(BrevoProperties.class);
                    assertThat(props.baseUrl()).isEqualTo("https://api.brevo.com");
                    assertThat(props.senderEmail()).isEqualTo("sender@example.com");
                    assertThat(props.templates()).containsEntry("email-verification", 1L);
                });
    }

    @EnableConfigurationProperties(BrevoProperties.class)
    private static class BrevoPropertiesConfig {}
}
