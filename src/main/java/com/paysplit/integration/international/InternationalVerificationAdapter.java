package com.paysplit.integration.international;

import com.paysplit.common.security.MaskingUtils;
import com.paysplit.kyc.domain.VerificationProvider;
import com.paysplit.kyc.domain.VerificationStatus;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Pluggable international verification adapter supporting non-NG operating regions
 * behind the common VerificationProvider port.
 */
@Component
public class InternationalVerificationAdapter implements VerificationProvider {

    private static final Logger LOG = LoggerFactory.getLogger(InternationalVerificationAdapter.class);

    @Override
    public String regionCode() {
        return "INTL";
    }

    @Override
    public VerificationResult startVerification(StartVerificationRequest request) {
        String maskedId = MaskingUtils.maskIdentifier(request.idValue());
        String normalized = request.idValue() == null
                ? ""
                : request.idValue().trim().toUpperCase(Locale.ROOT);
        boolean hasLiveness =
                request.selfieBase64() != null && !request.selfieBase64().isBlank();

        if (normalized.length() < 5 || normalized.startsWith("FAIL")) {
            return new VerificationResult(
                    "INTL_REJ_" + UUID.randomUUID().toString().substring(0, 8),
                    VerificationStatus.REJECTED,
                    "International identity document could not be verified.",
                    Map.of("providerName", "INTL_SANDBOX", "idMasked", maskedId));
        }

        if (normalized.startsWith("REVIEW")) {
            return new VerificationResult(
                    "INTL_REV_" + UUID.randomUUID().toString().substring(0, 8),
                    VerificationStatus.PENDING_REVIEW,
                    "Document submitted for manual compliance review.",
                    Map.of("providerName", "INTL_SANDBOX", "idMasked", maskedId));
        }

        if (!hasLiveness) {
            String ref = "INTL_DOC_" + UUID.randomUUID().toString().substring(0, 10);
            LOG.info(
                    "INTL_SANDBOX document matched region={} idType={} maskedId={} ref={}",
                    request.regionCode(),
                    request.idType(),
                    maskedId,
                    ref);
            return new VerificationResult(
                    ref,
                    VerificationStatus.IN_PROGRESS,
                    "Document accepted. Complete biometric liveness capture.",
                    Map.of("providerName", "INTL_SANDBOX", "idMasked", maskedId));
        }

        String ref = "INTL_APP_" + UUID.randomUUID().toString().substring(0, 10);
        return new VerificationResult(
                ref,
                VerificationStatus.APPROVED,
                "International identity and liveness approved.",
                Map.of("providerName", "INTL_SANDBOX", "idMasked", maskedId));
    }

    @Override
    public VerificationResult getStatus(String providerReference) {
        return new VerificationResult(
                providerReference,
                VerificationStatus.PENDING_REVIEW,
                "International check status queried",
                Map.of("providerName", "INTL_SANDBOX"));
    }

    @Override
    public boolean verifyWebhookSignature(byte[] rawPayload, String signatureHeader) {
        return signatureHeader != null && !signatureHeader.isBlank();
    }
}
