package com.paysplit.kyc.domain;

import java.util.Map;

/**
 * Hexagonal port isolating regional identity verification & liveness providers
 * (e.g., Dojah for Nigeria, pluggable international adapters) from core domain logic.
 */
public interface VerificationProvider {

    record StartVerificationRequest(
            String userId,
            String regionCode,
            String idType,
            String idValue,
            String firstName,
            String lastName,
            String dateOfBirth,
            String selfieBase64) {}

    record VerificationResult(
            String providerReference,
            VerificationStatus status,
            String message,
            Map<String, Object> metadata) {}

    String regionCode();

    VerificationResult startVerification(StartVerificationRequest request);

    VerificationResult getStatus(String providerReference);

    boolean verifyWebhookSignature(byte[] rawPayload, String signatureHeader);
}
