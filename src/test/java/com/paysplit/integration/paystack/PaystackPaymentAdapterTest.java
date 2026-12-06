package com.paysplit.integration.paystack;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.paysplit.account.domain.PaymentProvider.BankInfo;
import com.paysplit.account.domain.PaymentProvider.TransferRequest;
import com.paysplit.account.domain.PaymentProvider.TransferResponse;
import com.paysplit.account.domain.PaymentProvider.VirtualAccountDetails;
import com.paysplit.account.domain.PaymentProvider.VirtualAccountProvisionRequest;
import com.paysplit.account.domain.TransferStatus;
import com.paysplit.common.money.Money;
import com.paysplit.common.web.ApiException;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;

class PaystackPaymentAdapterTest {

    @Test
    void provisionVirtualAccountFallsBackCleanlyInTestModeWhenDvaIsUnavailable() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/customer", exchange -> {
            byte[] response = "{\"status\":true,\"data\":{\"customer_code\":\"CUS_realtest123\"}}"
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });
        server.createContext("/dedicated_account", exchange -> {
            byte[] response = ("{\"status\":false,\"message\":\"Dedicated NUBAN is not available for your business\","
                    + "\"code\":\"feature_unavailable\"}").getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(403, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });
        server.start();

        try {
            String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
            PaystackPaymentAdapter adapter = new PaystackPaymentAdapter(
                    new PaystackProperties(baseUrl, "sk_test_livekey_123", "test-bank"));

            VirtualAccountDetails details = adapter.provisionVirtualAccount(new VirtualAccountProvisionRequest(
                    "user-42", "ada@example.com", "Ada", "Lovelace", "+2348012345678"));

            assertThat(details.providerCustomerCode()).isEqualTo("CUS_realtest123");
            assertThat(details.accountNumber()).hasSize(10);
            assertThat(details.active()).isTrue();
        } finally {
            server.stop(0);
        }
    }

    @Test
    void listBanksPrependsTestBankAndResolveMaps422ToApiException() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/bank/resolve", exchange -> {
            byte[] response = "{\"status\":false,\"message\":\"Could not resolve account name.\"}"
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(422, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });
        server.createContext("/bank", exchange -> {
            byte[] response = ("{\"status\":true,\"data\":["
                    + "{\"code\":\"058\",\"name\":\"GTBank\",\"slug\":\"gtb\"},"
                    + "{\"code\":\"058\",\"name\":\"Guaranty Trust Bank\",\"slug\":\"gtbank\"}"
                    + "]}")
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });
        server.start();

        try {
            String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
            PaystackPaymentAdapter adapter = new PaystackPaymentAdapter(
                    new PaystackProperties(baseUrl, "sk_test_livekey_123", "test-bank"));

            List<BankInfo> banks = adapter.listBanks("NG");
            assertThat(banks).hasSize(2);
            assertThat(banks.getFirst().code()).isEqualTo("001");
            assertThat(banks.get(1).code()).isEqualTo("058");

            assertThatThrownBy(() -> adapter.resolveBankAccount("058", "0001234567"))
                    .isInstanceOf(ApiException.class)
                    .satisfies(ex -> {
                        ApiException apiEx = (ApiException) ex;
                        assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.UNPROCESSABLE_CONTENT);
                        assertThat(apiEx.getCode()).isEqualTo("BANK_ACCOUNT_RESOLUTION_FAILED");
                    });
        } finally {
            server.stop(0);
        }
    }

    @Test
    void initiateTransferSimulatesSandboxBank001AndFallsBackInTestMode() throws Exception {
        AtomicInteger recipientCalls = new AtomicInteger();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/transferrecipient", exchange -> {
            recipientCalls.incrementAndGet();
            byte[] response = "{\"status\":false,\"message\":\"Cannot resolve account\",\"code\":\"invalid_bank_code\"}"
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(400, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });
        server.start();

        try {
            String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
            PaystackPaymentAdapter testAdapter = new PaystackPaymentAdapter(
                    new PaystackProperties(baseUrl, "sk_test_livekey_123", "test-bank"));

            TransferResponse bank001Response = testAdapter.initiateTransfer(new TransferRequest(
                    "ref-001",
                    Money.ofMinor(15_000_000L, "NGN"),
                    "001",
                    "0000000000",
                    "TEST ACCOUNT 0000000000",
                    "Family Support"));
            assertThat(bank001Response.status()).isEqualTo(TransferStatus.SUCCESS);
            assertThat(bank001Response.providerReference()).isEqualTo("PS_TRF_TEST_ref-001");
            assertThat(recipientCalls.get()).isZero();

            TransferResponse fallbackResponse = testAdapter.initiateTransfer(new TransferRequest(
                    "ref-058",
                    Money.ofMinor(15_000_000L, "NGN"),
                    "058",
                    "0123456789",
                    "Ada Lovelace",
                    "Rent"));
            assertThat(fallbackResponse.status()).isEqualTo(TransferStatus.SUCCESS);
            assertThat(fallbackResponse.providerReference()).isEqualTo("PS_TRF_TEST_ref-058");
            assertThat(recipientCalls.get()).isEqualTo(1);

            PaystackPaymentAdapter liveAdapter = new PaystackPaymentAdapter(
                    new PaystackProperties(baseUrl, "sk_live_key_123", "wema-bank"));
            assertThatThrownBy(() -> liveAdapter.initiateTransfer(new TransferRequest(
                    "ref-live",
                    Money.ofMinor(15_000_000L, "NGN"),
                    "058",
                    "0123456789",
                    "Ada Lovelace",
                    "Rent")))
                    .isInstanceOf(HttpClientErrorException.BadRequest.class);
        } finally {
            server.stop(0);
        }
    }
}
