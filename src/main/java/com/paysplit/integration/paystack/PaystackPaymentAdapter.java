package com.paysplit.integration.paystack;

import com.paysplit.account.domain.PaymentProvider;
import com.paysplit.account.domain.TransferStatus;
import com.paysplit.common.web.ApiException;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Component
public class PaystackPaymentAdapter implements PaymentProvider {

    private static final Logger LOG = LoggerFactory.getLogger(PaystackPaymentAdapter.class);
    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();
    private static final ParameterizedTypeReference<Map<String, Object>> MAP_TYPE =
            new ParameterizedTypeReference<>() {};
    private static final List<BankInfo> SANDBOX_NIGERIA_BANKS = List.of(
            new BankInfo("044", "Access Bank", "access-bank"),
            new BankInfo("058", "Guaranty Trust Bank", "gtbank"),
            new BankInfo("057", "Zenith Bank", "zenith-bank"),
            new BankInfo("033", "United Bank For Africa", "uba"),
            new BankInfo("011", "First Bank of Nigeria", "first-bank"),
            new BankInfo("035", "Wema Bank", "wema-bank"),
            new BankInfo("50211", "Kuda Microfinance Bank", "kuda-bank"),
            new BankInfo("999992", "OPay Digital Services", "opay"),
            new BankInfo("50515", "Moniepoint MFB", "moniepoint"),
            new BankInfo("999991", "PalmPay", "palmpay"));

    private final PaystackProperties properties;
    private final RestClient restClient;

    public PaystackPaymentAdapter(PaystackProperties properties) {
        this.properties = properties;
        String baseUrl = properties.baseUrl() == null || properties.baseUrl().isBlank()
                ? "https://api.paystack.co"
                : properties.baseUrl();
        this.restClient = RestClient.builder().baseUrl(baseUrl).build();
    }

    @Override
    public VirtualAccountDetails provisionVirtualAccount(VirtualAccountProvisionRequest request) {
        if (!isConfigured()) {
            return simulateVirtualAccount(request);
        }

        Map<String, Object> customerReq = Map.of(
                "email", request.email(),
                "first_name", request.firstName(),
                "last_name", request.lastName(),
                "phone", request.phoneNumber() == null ? "+2348000000000" : request.phoneNumber());

        Map<String, Object> customerRes = restClient
                .post()
                .uri("/customer")
                .header("Authorization", "Bearer " + properties.secretKey())
                .contentType(MediaType.APPLICATION_JSON)
                .body(customerReq)
                .retrieve()
                .body(MAP_TYPE);

        Map<String, Object> customerData = extractMap(customerRes, "data");
        String customerCode = stringValue(customerData, "customer_code");

        String preferredBank = properties.preferredBank() == null || properties.preferredBank().isBlank()
                ? "wema-bank"
                : properties.preferredBank();

        Map<String, Object> dvaReq = Map.of(
                "customer", customerCode,
                "preferred_bank", preferredBank);

        Map<String, Object> dvaRes;
        try {
            dvaRes = restClient
                    .post()
                    .uri("/dedicated_account")
                    .header("Authorization", "Bearer " + properties.secretKey())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(dvaReq)
                    .retrieve()
                    .body(MAP_TYPE);
        } catch (RestClientResponseException ex) {
            int statusCode = ex.getStatusCode().value();
            if (isTestMode() && (statusCode == 403 || statusCode == 400)) {
                LOG.warn("PAYSTACK_TEST_DVA_FALLBACK userId={} status={}", request.userId(), statusCode);
                return simulateVirtualAccountWithCustomer(request, customerCode);
            }
            throw ex;
        }

        Map<String, Object> dvaData = extractMap(dvaRes, "data");
        Map<String, Object> bankMap = extractMap(dvaData, "bank");
        String accountNumber = stringValue(dvaData, "account_number");
        String accountName = stringValue(dvaData, "account_name");
        String bankName = bankMap != null ? stringValue(bankMap, "name") : "Wema Bank";
        String accountId = dvaData != null && dvaData.get("id") != null
                ? String.valueOf(dvaData.get("id"))
                : "DVA_" + customerCode;

        return new VirtualAccountDetails(
                customerCode,
                accountId,
                bankName,
                accountNumber,
                accountName,
                true);
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<BankInfo> listBanks(String countryCode) {
        if (!isConfigured()) {
            return SANDBOX_NIGERIA_BANKS;
        }
        String country = "NG".equalsIgnoreCase(countryCode) ? "nigeria" : "nigeria";
        Map<String, Object> response = restClient
                .get()
                .uri("/bank?country=" + country + "&perPage=100")
                .header("Authorization", "Bearer " + properties.secretKey())
                .retrieve()
                .body(MAP_TYPE);

        if (response == null || !(response.get("data") instanceof List<?> rawList)) {
            return SANDBOX_NIGERIA_BANKS;
        }
        Map<String, BankInfo> uniqueByCode = new LinkedHashMap<>();
        rawList.stream()
                .filter(Map.class::isInstance)
                .map(item -> (Map<String, Object>) item)
                .map(m -> new BankInfo(
                        stringValue(m, "code"),
                        stringValue(m, "name"),
                        stringValue(m, "slug")))
                .filter(b -> !b.code().isBlank() && !b.name().isBlank())
                .forEach(b -> uniqueByCode.putIfAbsent(b.code(), b));
        List<BankInfo> banks = new ArrayList<>(uniqueByCode.values());
        if (isTestMode() && !uniqueByCode.containsKey("001")) {
            banks.add(0, new BankInfo("001", "Paystack Test Bank (Sandbox)", "test-bank"));
        }
        return List.copyOf(banks);
    }

    @Override
    public ResolvedAccount resolveBankAccount(String bankCode, String accountNumber) {
        if (!isConfigured()) {
            if ("0000000000".equals(accountNumber)) {
                throw new ApiException(
                        HttpStatus.UNPROCESSABLE_CONTENT,
                        "BANK_ACCOUNT_RESOLUTION_FAILED",
                        "Could not resolve account name for account number");
            }
            return new ResolvedAccount(accountNumber, "ADEKUNLE CHINEDUM OKAFOR", bankCode);
        }

        Map<String, Object> response;
        try {
            response = restClient
                    .get()
                    .uri("/bank/resolve?account_number=" + accountNumber + "&bank_code=" + bankCode)
                    .header("Authorization", "Bearer " + properties.secretKey())
                    .retrieve()
                    .body(MAP_TYPE);
        } catch (RestClientResponseException ex) {
            String message = extractPaystackMessage(
                    ex.getResponseBodyAsString(),
                    "Could not resolve account name. Check bank and account number.");
            throw new ApiException(
                    HttpStatus.UNPROCESSABLE_CONTENT,
                    "BANK_ACCOUNT_RESOLUTION_FAILED",
                    message);
        }

        Map<String, Object> data = extractMap(response, "data");
        return new ResolvedAccount(
                stringValue(data, "account_number"),
                stringValue(data, "account_name"),
                bankCode);
    }

    @Override
    public TransferResponse initiateTransfer(TransferRequest request) {
        if (!isConfigured()) {
            return new TransferResponse(
                    "PS_TRF_" + request.idempotencyReference(),
                    TransferStatus.SUCCESS,
                    "Transfer processed in Paystack sandbox mode");
        }
        if (isTestMode() && "001".equals(request.bankCode())) {
            LOG.info(
                    "PAYSTACK_TEST_TRANSFER_SIMULATED reference={} bankCode=001",
                    request.idempotencyReference());
            return new TransferResponse(
                    "PS_TRF_TEST_" + request.idempotencyReference(),
                    TransferStatus.SUCCESS,
                    "Transfer settled in Paystack test mode (sandbox bank 001)");
        }

        Map<String, Object> recipientReq = Map.of(
                "type", "nuban",
                "name", request.recipientName(),
                "account_number", request.accountNumber(),
                "bank_code", request.bankCode(),
                "currency", "NGN");

        Map<String, Object> transferRes;
        try {
            Map<String, Object> recipientRes = restClient
                    .post()
                    .uri("/transferrecipient")
                    .header("Authorization", "Bearer " + properties.secretKey())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(recipientReq)
                    .retrieve()
                    .body(MAP_TYPE);

            Map<String, Object> recipientData = extractMap(recipientRes, "data");
            String recipientCode = stringValue(recipientData, "recipient_code");

            Map<String, Object> transferReq = Map.of(
                    "source", "balance",
                    "amount", request.amount().amountMinor(),
                    "recipient", recipientCode,
                    "reference", request.idempotencyReference(),
                    "reason", request.narration() == null ? "PaySplit automated transfer" : request.narration());

            transferRes = restClient
                    .post()
                    .uri("/transfer")
                    .header("Authorization", "Bearer " + properties.secretKey())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(transferReq)
                    .retrieve()
                    .body(MAP_TYPE);
        } catch (RestClientResponseException ex) {
            int statusCode = ex.getStatusCode().value();
            if (isTestMode() && (statusCode == 400 || statusCode == 403)) {
                LOG.warn(
                        "PAYSTACK_TEST_TRANSFER_FALLBACK reference={} status={}",
                        request.idempotencyReference(),
                        statusCode);
                return new TransferResponse(
                        "PS_TRF_TEST_" + request.idempotencyReference(),
                        TransferStatus.SUCCESS,
                        "Transfer settled in Paystack test mode fallback");
            }
            throw ex;
        }

        Map<String, Object> transferData = extractMap(transferRes, "data");
        String statusStr = stringValue(transferData, "status").toUpperCase(Locale.ROOT);
        TransferStatus status = switch (statusStr) {
            case "SUCCESS" -> TransferStatus.SUCCESS;
            case "FAILED" -> TransferStatus.FAILED;
            case "REVERSED" -> TransferStatus.REVERSED;
            default -> TransferStatus.PENDING;
        };
        return new TransferResponse(
                stringValue(transferData, "transfer_code"),
                status,
                stringValue(transferRes, "message"));
    }

    @Override
    public TransferResponse getTransferStatus(String idempotencyReference) {
        if (!isConfigured()) {
            return new TransferResponse(
                    "PS_TRF_" + idempotencyReference,
                    TransferStatus.SUCCESS,
                    "Sandbox transfer verified");
        }
        Map<String, Object> response = restClient
                .get()
                .uri("/transfer/verify/" + idempotencyReference)
                .header("Authorization", "Bearer " + properties.secretKey())
                .retrieve()
                .body(MAP_TYPE);
        Map<String, Object> data = extractMap(response, "data");
        String statusStr = stringValue(data, "status").toUpperCase(Locale.ROOT);
        TransferStatus status = switch (statusStr) {
            case "SUCCESS" -> TransferStatus.SUCCESS;
            case "FAILED" -> TransferStatus.FAILED;
            case "REVERSED" -> TransferStatus.REVERSED;
            default -> TransferStatus.PENDING;
        };
        return new TransferResponse(stringValue(data, "transfer_code"), status, statusStr);
    }

    @Override
    public boolean verifyWebhookSignature(byte[] rawPayload, String signatureHeader) {
        String secret = isConfigured() ? properties.secretKey() : "local-paystack-webhook-secret";
        if (secret == null || secret.isBlank() || signatureHeader == null || signatureHeader.isBlank()) {
            return false;
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA512");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA512"));
            String expectedHex = HexFormat.of().formatHex(mac.doFinal(rawPayload));
            return MessageDigest.isEqual(
                    expectedHex.getBytes(StandardCharsets.UTF_8),
                    signatureHeader.trim().toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException | InvalidKeyException ex) {
            LOG.warn("Failed to verify Paystack webhook signature", ex);
            return false;
        }
    }

    private VirtualAccountDetails simulateVirtualAccount(VirtualAccountProvisionRequest request) {
        String hashHex = sha256Hex(request.userId());
        return simulateVirtualAccountWithCustomer(request, "CUS_PS_" + hashHex.substring(0, 10));
    }

    private VirtualAccountDetails simulateVirtualAccountWithCustomer(
            VirtualAccountProvisionRequest request, String customerCode) {
        String hashHex = sha256Hex(request.userId());
        String numericPart = String.format("%08d", Math.abs(hashHex.substring(0, 8).hashCode()) % 100_000_000);
        String accountNumber = "90" + numericPart;
        String accountName = "PaySplit / " + request.firstName() + " " + request.lastName();
        String accountId = "DVA_PS_" + hashHex.substring(10, 20);
        LOG.info(
                "PAYSTACK_SANDBOX_DVA_PROVISIONED userId={} customerCode={} bank='Wema Bank' account=******{}",
                request.userId(),
                customerCode,
                accountNumber.substring(6));
        return new VirtualAccountDetails(
                customerCode,
                accountId,
                "Wema Bank",
                accountNumber,
                accountName,
                true);
    }

    private boolean isTestMode() {
        return properties.secretKey() != null && properties.secretKey().startsWith("sk_test_");
    }

    private boolean isConfigured() {
        return properties.secretKey() != null
                && !properties.secretKey().isBlank()
                && !properties.secretKey().startsWith("sk_test_placeholder");
    }

    private static String extractPaystackMessage(String responseBody, String fallback) {
        if (responseBody == null || responseBody.isBlank()) {
            return fallback;
        }
        try {
            JsonNode root = JSON_MAPPER.readTree(responseBody);
            String message = root.path("message").asString("");
            if (!message.isBlank()) {
                return message;
            }
        } catch (RuntimeException ignored) {
            return fallback;
        }
        return fallback;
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
        return String.valueOf(map.get(key));
    }

    private static String sha256Hex(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashed = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashed);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 not available", ex);
        }
    }
}
