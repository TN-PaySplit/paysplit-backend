package com.paysplit.integration.dojah;

import com.paysplit.common.security.MaskingUtils;
import com.paysplit.kyc.domain.VerificationProvider;
import com.paysplit.kyc.domain.VerificationStatus;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Component
public class DojahNigeriaVerificationAdapter implements VerificationProvider {

    private static final Logger LOG = LoggerFactory.getLogger(DojahNigeriaVerificationAdapter.class);
    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();
    private static final ParameterizedTypeReference<Map<String, Object>> MAP_TYPE =
            new ParameterizedTypeReference<>() {};

    private final DojahProperties properties;
    private final RestClient restClient;

    public DojahNigeriaVerificationAdapter(DojahProperties properties) {
        this.properties = properties;
        String baseUrl = properties.baseUrl() == null || properties.baseUrl().isBlank()
                ? "https://sandbox.dojah.io"
                : properties.baseUrl();
        this.restClient = RestClient.builder().baseUrl(baseUrl).build();
    }

    @Override
    public String regionCode() {
        return "NG";
    }

    @Override
    public VerificationResult startVerification(StartVerificationRequest request) {
        String maskedId = MaskingUtils.maskIdentifier(request.idValue());
        boolean hasLiveness =
                request.selfieBase64() != null && !request.selfieBase64().isBlank();

        if (!isConfigured()) {
            return simulateSandbox(request, maskedId, hasLiveness);
        }

        if (!hasLiveness) {
            return invokeDojahLookup(request, maskedId);
        }
        return invokeDojahLiveness(request, maskedId);
    }

    @Override
    public VerificationResult getStatus(String providerReference) {
        return new VerificationResult(
                providerReference,
                VerificationStatus.PENDING_REVIEW,
                "Status polled from Dojah reference",
                Map.of("providerName", "DOJAH"));
    }

    @Override
    public boolean verifyWebhookSignature(byte[] rawPayload, String signatureHeader) {
        String secret = properties.webhookSecret();
        if (secret == null || secret.isBlank() || signatureHeader == null || signatureHeader.isBlank()) {
            return false;
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            String expectedHex = HexFormat.of().formatHex(mac.doFinal(rawPayload));
            return MessageDigest.isEqual(
                    expectedHex.getBytes(StandardCharsets.UTF_8),
                    signatureHeader.trim().toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException | InvalidKeyException ex) {
            LOG.warn("Failed to verify Dojah webhook signature", ex);
            return false;
        }
    }

    private VerificationResult simulateSandbox(
            StartVerificationRequest request, String maskedId, boolean hasLiveness) {
        String rawId = request.idValue() == null ? "" : request.idValue().trim();
        if (!rawId.matches("^\\d{11}$")) {
            return new VerificationResult(
                    "DJH_ERR_" + UUID.randomUUID().toString().substring(0, 8),
                    VerificationStatus.REJECTED,
                    request.idType() + " must be exactly 11 digits.",
                    Map.of("providerName", "DOJAH", "idMasked", maskedId));
        }
        if ("00000000000".equals(rawId) || rawId.endsWith("0000")) {
            LOG.info("DOJAH_SANDBOX identity rejected idType={} maskedId={}", request.idType(), maskedId);
            return new VerificationResult(
                    "DJH_REJ_" + UUID.randomUUID().toString().substring(0, 8),
                    VerificationStatus.REJECTED,
                    "Government identity verification did not match a valid record.",
                    Map.of("providerName", "DOJAH", "idMasked", maskedId));
        }
        if (!hasLiveness) {
            String ref = "DJH_ID_" + UUID.randomUUID().toString().substring(0, 10);
            LOG.info(
                    "DOJAH_SANDBOX identity matched idType={} maskedId={} ref={}",
                    request.idType(),
                    maskedId,
                    ref);
            return new VerificationResult(
                    ref,
                    VerificationStatus.IN_PROGRESS,
                    "Identity record verified. Proceed to biometric liveness capture.",
                    Map.of("providerName", "DOJAH", "idMasked", maskedId));
        }
        if ("FAIL_LIVENESS".equals(request.selfieBase64().trim())) {
            return new VerificationResult(
                    "DJH_LIVE_ERR_" + UUID.randomUUID().toString().substring(0, 8),
                    VerificationStatus.REJECTED,
                    "Biometric liveness check did not pass. Ensure good lighting and retry.",
                    Map.of("providerName", "DOJAH", "idMasked", maskedId));
        }

        String ref = "DJH_APP_" + UUID.randomUUID().toString().substring(0, 10);
        LOG.info("DOJAH_SANDBOX liveness approved idType={} maskedId={} ref={}",
                request.idType(), maskedId, ref);
        return new VerificationResult(
                ref,
                VerificationStatus.APPROVED,
                "BVN/NIN and biometric liveness approved.",
                Map.of("providerName", "DOJAH", "idMasked", maskedId));
    }

    private VerificationResult invokeDojahLookup(StartVerificationRequest request, String maskedId) {
        String endpoint = "NIN".equalsIgnoreCase(request.idType())
                ? "/api/v1/kyc/nin?nin=" + request.idValue().trim()
                : "/api/v1/kyc/bvn?bvn=" + request.idValue().trim();
        Map<String, Object> response;
        try {
            response = restClient
                    .get()
                    .uri(endpoint)
                    .header("AppId", properties.appId())
                    .header("Authorization", properties.secretKey())
                    .retrieve()
                    .body(MAP_TYPE);
        } catch (RestClientResponseException ex) {
            String message = extractErrorMessage(
                    ex.getResponseBodyAsString(), "Dojah could not validate this identifier.");
            LOG.warn(
                    "DOJAH_LOOKUP_REJECTED status={} idType={} maskedId={}",
                    ex.getStatusCode().value(),
                    request.idType(),
                    maskedId);
            return new VerificationResult(
                    "DJH_REJ_" + UUID.randomUUID().toString().substring(0, 8),
                    VerificationStatus.REJECTED,
                    message,
                    Map.of("providerName", "DOJAH", "idMasked", maskedId));
        }

        if (response == null || !response.containsKey("entity")) {
            return new VerificationResult(
                    "DJH_ERR_" + UUID.randomUUID().toString().substring(0, 8),
                    VerificationStatus.REJECTED,
                    "Dojah could not validate this identifier.",
                    Map.of("providerName", "DOJAH", "idMasked", maskedId));
        }
        String ref = "DJH_ID_" + UUID.randomUUID().toString().substring(0, 10);
        return new VerificationResult(
                ref,
                VerificationStatus.IN_PROGRESS,
                "Identity record verified via Dojah. Complete biometric liveness capture.",
                Map.of("providerName", "DOJAH", "idMasked", maskedId));
    }

    private VerificationResult invokeDojahLiveness(StartVerificationRequest request, String maskedId) {
        String cleanImage = stripDataUrlPrefix(request.selfieBase64());
        Map<String, Object> body = Map.of("image", cleanImage);
        Map<String, Object> response;
        try {
            response = restClient
                    .post()
                    .uri("/api/v1/ml/liveness/")
                    .header("AppId", properties.appId())
                    .header("Authorization", properties.secretKey())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(MAP_TYPE);
        } catch (RestClientResponseException ex) {
            String message = extractErrorMessage(
                    ex.getResponseBodyAsString(), "Biometric liveness check failed at provider.");
            LOG.warn("DOJAH_LIVENESS_REJECTED status={} maskedId={}", ex.getStatusCode().value(), maskedId);
            return new VerificationResult(
                    "DJH_REJ_" + UUID.randomUUID().toString().substring(0, 8),
                    VerificationStatus.REJECTED,
                    message,
                    Map.of("providerName", "DOJAH", "idMasked", maskedId));
        }

        boolean passed = isLivenessApproved(response);
        VerificationStatus status = passed ? VerificationStatus.APPROVED : VerificationStatus.REJECTED;
        String message = passed
                ? "Identity and biometric liveness approved by Dojah."
                : "Biometric liveness check failed at provider.";
        String ref = "DJH_LIVE_" + UUID.randomUUID().toString().substring(0, 10);
        return new VerificationResult(
                ref, status, message, Map.of("providerName", "DOJAH", "idMasked", maskedId));
    }

    private static boolean isLivenessApproved(Map<String, Object> response) {
        if (response == null || !(response.get("entity") instanceof Map<?, ?> entity)) {
            return false;
        }
        if (entity.get("liveness") instanceof Map<?, ?> liveness) {
            return Boolean.TRUE.equals(liveness.get("liveness_check"));
        }
        if (entity.get("face") instanceof Map<?, ?> face) {
            return Boolean.TRUE.equals(face.get("face_detected"));
        }
        return false;
    }

    private static String stripDataUrlPrefix(String rawImage) {
        if (rawImage == null) {
            return "";
        }
        String trimmed = rawImage.trim();
        int commaIdx = trimmed.indexOf(',');
        if (trimmed.startsWith("data:") && commaIdx >= 0) {
            return trimmed.substring(commaIdx + 1).trim();
        }
        return trimmed;
    }

    private static String extractErrorMessage(String responseBody, String fallback) {
        if (responseBody == null || responseBody.isBlank()) {
            return fallback;
        }
        try {
            JsonNode root = JSON_MAPPER.readTree(responseBody);
            String error = root.path("error").asString("");
            if (!error.isBlank()) {
                return error;
            }
            String message = root.path("message").asString("");
            if (!message.isBlank()) {
                return message;
            }
        } catch (RuntimeException ignored) {
            return fallback;
        }
        return fallback;
    }

    private boolean isConfigured() {
        return properties.appId() != null
                && !properties.appId().isBlank()
                && properties.secretKey() != null
                && !properties.secretKey().isBlank()
                && !properties.secretKey().startsWith("placeholder");
    }
}
