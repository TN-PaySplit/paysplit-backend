package com.paysplit.integration.dojah;

import static org.assertj.core.api.Assertions.assertThat;

import com.paysplit.kyc.domain.VerificationProvider.StartVerificationRequest;
import com.paysplit.kyc.domain.VerificationProvider.VerificationResult;
import com.paysplit.kyc.domain.VerificationStatus;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

class DojahNigeriaVerificationAdapterTest {

    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();
    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {};

    @Test
    void livenessStripsDataUrlPrefixAndApprovesWhenLivenessCheckIsTrue() throws Exception {
        AtomicReference<String> receivedPath = new AtomicReference<>();
        AtomicReference<Map<String, Object>> receivedBody = new AtomicReference<>();

        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/v1/ml/liveness/", exchange -> {
            receivedPath.set(exchange.getRequestURI().getPath());
            byte[] bytes = exchange.getRequestBody().readAllBytes();
            receivedBody.set(JSON_MAPPER.readValue(new String(bytes, StandardCharsets.UTF_8), MAP_TYPE));
            byte[] response = ("{\"entity\":{\"face\":{\"face_detected\":true},"
                    + "\"liveness\":{\"liveness_check\":true,\"liveness_probability\":98}}}")
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });
        server.start();

        try {
            String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
            DojahNigeriaVerificationAdapter adapter = new DojahNigeriaVerificationAdapter(
                    new DojahProperties(baseUrl, "app-123", "dojah-live-key", "wh-secret"));

            VerificationResult result = adapter.startVerification(new StartVerificationRequest(
                    "user-1",
                    "NG",
                    "NIN",
                    "70123456789",
                    "Ada",
                    "Lovelace",
                    null,
                    "data:image/jpeg;base64,/9j/4AAQSkZJRgABAQ=="));

            assertThat(receivedPath.get()).isEqualTo("/api/v1/ml/liveness/");
            assertThat(receivedBody.get()).containsEntry("image", "/9j/4AAQSkZJRgABAQ==");
            assertThat(result.status()).isEqualTo(VerificationStatus.APPROVED);
        } finally {
            server.stop(0);
        }
    }

    @Test
    void lookupReturnsRejectedCleanlyWhenDojahReturns4xx() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/v1/kyc/bvn", exchange -> {
            byte[] response = "{\"error\":\"BVN Not Found\"}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(400, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });
        server.start();

        try {
            String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
            DojahNigeriaVerificationAdapter adapter = new DojahNigeriaVerificationAdapter(
                    new DojahProperties(baseUrl, "app-123", "dojah-live-key", "wh-secret"));

            VerificationResult result = adapter.startVerification(new StartVerificationRequest(
                    "user-1", "NG", "BVN", "22222222229", "Ada", "Lovelace", null, null));

            assertThat(result.status()).isEqualTo(VerificationStatus.REJECTED);
            assertThat(result.message()).isEqualTo("BVN Not Found");
        } finally {
            server.stop(0);
        }
    }
}
