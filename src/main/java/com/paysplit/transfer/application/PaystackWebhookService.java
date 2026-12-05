package com.paysplit.transfer.application;

import com.paysplit.account.domain.PaymentProvider;
import com.paysplit.account.domain.SalaryAccountEntity;
import com.paysplit.account.domain.SalaryAccountRepository;
import com.paysplit.account.domain.SalaryAccountStatus;
import com.paysplit.account.domain.TransferStatus;
import com.paysplit.common.web.ApiException;
import com.paysplit.split.application.SalaryDepositService;
import com.paysplit.split.application.SplitExecutionService;
import com.paysplit.split.domain.SalaryDepositEntity;
import com.paysplit.transfer.domain.WebhookEventEntity;
import com.paysplit.transfer.domain.WebhookEventRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Service
public class PaystackWebhookService {

    private static final Logger LOG = LoggerFactory.getLogger(PaystackWebhookService.class);
    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {};

    private final PaymentProvider paymentProvider;
    private final WebhookEventRepository webhookEventRepository;
    private final SalaryAccountRepository salaryAccountRepository;
    private final SalaryDepositService salaryDepositService;
    private final SplitExecutionService splitExecutionService;
    private final TransferSettlementService transferSettlementService;
    private final JsonMapper jsonMapper;

    public PaystackWebhookService(
            PaymentProvider paymentProvider,
            WebhookEventRepository webhookEventRepository,
            SalaryAccountRepository salaryAccountRepository,
            SalaryDepositService salaryDepositService,
            SplitExecutionService splitExecutionService,
            TransferSettlementService transferSettlementService,
            JsonMapper jsonMapper) {
        this.paymentProvider = paymentProvider;
        this.webhookEventRepository = webhookEventRepository;
        this.salaryAccountRepository = salaryAccountRepository;
        this.salaryDepositService = salaryDepositService;
        this.splitExecutionService = splitExecutionService;
        this.transferSettlementService = transferSettlementService;
        this.jsonMapper = jsonMapper;
    }

    public Map<String, Object> processPaystackWebhook(byte[] rawPayload, String signatureHeader) {
        if (rawPayload == null || rawPayload.length == 0) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST, "EMPTY_WEBHOOK_PAYLOAD", "Webhook body is required");
        }
        if (!paymentProvider.verifyWebhookSignature(rawPayload, signatureHeader)) {
            throw new ApiException(
                    HttpStatus.UNAUTHORIZED,
                    "INVALID_WEBHOOK_SIGNATURE",
                    "Invalid Paystack webhook signature");
        }

        Map<String, Object> payload = parsePayload(rawPayload);
        String eventType = stringValue(payload, "event");
        Map<String, Object> data = extractMap(payload, "data");
        String payloadHash = sha256Hex(rawPayload);
        String providerEventId = resolveProviderEventId(eventType, data, payloadHash);

        if (webhookEventRepository.existsByProviderAndProviderEventId("PAYSTACK", providerEventId)) {
            return Map.of("status", "duplicate_ignored", "eventId", providerEventId);
        }

        WebhookEventEntity eventRecord;
        try {
            eventRecord = webhookEventRepository.save(new WebhookEventEntity(
                    "PAYSTACK",
                    providerEventId,
                    eventType,
                    payloadHash,
                    payload,
                    "RECEIVED"));
        } catch (DataIntegrityViolationException ex) {
            return Map.of("status", "duplicate_ignored", "eventId", providerEventId);
        }

        try {
            switch (eventType) {
                case "charge.success" -> handleChargeSuccess(data, providerEventId);
                case "transfer.success" -> handleTransferSuccess(data);
                case "transfer.failed" -> handleTransferFailure(data, TransferStatus.FAILED);
                case "transfer.reversed" -> handleTransferFailure(data, TransferStatus.REVERSED);
                default -> {
                    eventRecord.markProcessed("IGNORED", "Unhandled Paystack event type: " + eventType);
                    webhookEventRepository.save(eventRecord);
                    return Map.of("status", "ignored", "eventType", eventType);
                }
            }
            eventRecord.markProcessed("PROCESSED", null);
            webhookEventRepository.save(eventRecord);
            return Map.of("status", "processed", "eventType", eventType);
        } catch (RuntimeException ex) {
            LOG.error("Failed processing Paystack webhook eventType={}", eventType, ex);
            eventRecord.markProcessed("FAILED", truncate(ex.getMessage(), 255));
            webhookEventRepository.save(eventRecord);
            throw ex;
        }
    }

    private void handleChargeSuccess(Map<String, Object> data, String fallbackRef) {
        if (data == null) {
            return;
        }
        long amountMinor = longValue(data.get("amount"));
        if (amountMinor <= 0L) {
            return;
        }

        String reference = stringValue(data, "reference");
        if (reference.isBlank()) {
            reference = fallbackRef;
        }
        String currency = stringValue(data, "currency");
        if (currency.isBlank()) {
            currency = "NGN";
        }

        SalaryAccountEntity account = resolveTargetSalaryAccount(data);
        if (account == null) {
            LOG.warn("No active salary account matched Paystack charge.success reference={}", reference);
            return;
        }

        String senderName = resolveSenderName(data, account);
        Instant paidAt = parseInstantOrNow(stringValue(data, "paid_at"));

        SalaryDepositEntity deposit = salaryDepositService.recordConfirmedDeposit(
                account.getUserId(),
                account.getId(),
                "PAYSTACK",
                reference,
                senderName,
                amountMinor,
                currency,
                paidAt);

        splitExecutionService.executeAutomaticSplitForDeposit(deposit.getId());
    }

    private void handleTransferSuccess(Map<String, Object> data) {
        if (data == null) {
            return;
        }
        String reference = stringValue(data, "reference");
        String transferCode = stringValue(data, "transfer_code");
        String message = stringValue(data, "reason");
        transferSettlementService.settleTransferSuccess(
                reference, transferCode, message.isBlank() ? "Transfer settled via Paystack webhook" : message);
    }

    private void handleTransferFailure(Map<String, Object> data, TransferStatus status) {
        if (data == null) {
            return;
        }
        String reference = stringValue(data, "reference");
        String transferCode = stringValue(data, "transfer_code");
        String message = stringValue(data, "reason");
        if (message.isBlank()) {
            message = status == TransferStatus.REVERSED
                    ? "Transfer reversed by payment provider"
                    : "Transfer failed at payment provider";
        }
        transferSettlementService.reverseTransferFailure(reference, transferCode, status, message);
    }

    private SalaryAccountEntity resolveTargetSalaryAccount(Map<String, Object> data) {
        Map<String, Object> metadata = extractMap(data, "metadata");
        String metaAccountNumber = stringValue(metadata, "receiver_account_number");
        if (!metaAccountNumber.isBlank()) {
            SalaryAccountEntity found = salaryAccountRepository
                    .findByAccountNumberAndStatus(metaAccountNumber, SalaryAccountStatus.ACTIVE)
                    .orElse(null);
            if (found != null) {
                return found;
            }
        }

        Map<String, Object> authorization = extractMap(data, "authorization");
        String authAccountNumber = stringValue(authorization, "receiver_bank_account_number");
        if (!authAccountNumber.isBlank()) {
            SalaryAccountEntity found = salaryAccountRepository
                    .findByAccountNumberAndStatus(authAccountNumber, SalaryAccountStatus.ACTIVE)
                    .orElse(null);
            if (found != null) {
                return found;
            }
        }

        String directAccountNumber = stringValue(data, "account_number");
        if (!directAccountNumber.isBlank()) {
            SalaryAccountEntity found = salaryAccountRepository
                    .findByAccountNumberAndStatus(directAccountNumber, SalaryAccountStatus.ACTIVE)
                    .orElse(null);
            if (found != null) {
                return found;
            }
        }

        Map<String, Object> customer = extractMap(data, "customer");
        String customerCode = stringValue(customer, "customer_code");
        if (!customerCode.isBlank()) {
            return salaryAccountRepository
                    .findByProviderCustomerCodeAndStatus(customerCode, SalaryAccountStatus.ACTIVE)
                    .orElse(null);
        }
        return null;
    }

    private static String resolveSenderName(Map<String, Object> data, SalaryAccountEntity account) {
        Map<String, Object> metadata = extractMap(data, "metadata");
        String fromMeta = stringValue(metadata, "sender_name");
        if (!fromMeta.isBlank()) {
            return fromMeta;
        }
        Map<String, Object> authorization = extractMap(data, "authorization");
        String fromAuth = stringValue(authorization, "sender_name");
        if (!fromAuth.isBlank()) {
            return fromAuth;
        }
        if (account.getEmployerName() != null && !account.getEmployerName().isBlank()) {
            return account.getEmployerName();
        }
        return "Salary Deposit";
    }

    private Map<String, Object> parsePayload(byte[] rawPayload) {
        try {
            return jsonMapper.readValue(new String(rawPayload, StandardCharsets.UTF_8), MAP_TYPE);
        } catch (RuntimeException ex) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST, "INVALID_WEBHOOK_JSON", "Malformed JSON webhook body");
        }
    }

    private static String resolveProviderEventId(
            String eventType, Map<String, Object> data, String payloadHash) {
        String idVal = data != null ? stringValue(data, "id") : "";
        if (!idVal.isBlank()) {
            return eventType + ":" + idVal;
        }
        String refVal = data != null ? stringValue(data, "reference") : "";
        if (!refVal.isBlank()) {
            return eventType + ":" + refVal;
        }
        return eventType + ":" + payloadHash;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> extractMap(Map<String, Object> parent, String key) {
        if (parent == null) {
            return null;
        }
        Object val = parent.get(key);
        if (val instanceof Map<?, ?> map) {
            return (Map<String, Object>) map;
        }
        return null;
    }

    private static String stringValue(Map<String, Object> map, String key) {
        if (map == null || map.get(key) == null) {
            return "";
        }
        return String.valueOf(map.get(key)).trim();
    }

    private static long longValue(Object value) {
        if (value instanceof Number number) {
            return number.longValue();
        }
        if (value instanceof String str && !str.isBlank()) {
            try {
                return Long.parseLong(str.trim());
            } catch (NumberFormatException ignored) {
                return 0L;
            }
        }
        return 0L;
    }

    private static Instant parseInstantOrNow(String raw) {
        if (raw == null || raw.isBlank()) {
            return Instant.now();
        }
        try {
            return Instant.parse(raw);
        } catch (RuntimeException ignored) {
            return Instant.now();
        }
    }

    private static String sha256Hex(byte[] raw) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(raw)).toLowerCase(Locale.ROOT);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    private static String truncate(String val, int max) {
        if (val == null) {
            return null;
        }
        return val.length() <= max ? val : val.substring(0, max);
    }
}
