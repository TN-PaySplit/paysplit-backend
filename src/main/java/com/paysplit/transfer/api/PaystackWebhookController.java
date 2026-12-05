package com.paysplit.transfer.api;

import com.paysplit.transfer.application.PaystackWebhookService;
import java.util.Map;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/webhooks")
public class PaystackWebhookController {

    private final PaystackWebhookService paystackWebhookService;

    public PaystackWebhookController(PaystackWebhookService paystackWebhookService) {
        this.paystackWebhookService = paystackWebhookService;
    }

    @PostMapping("/paystack")
    public Map<String, Object> handlePaystackWebhook(
            @RequestBody byte[] rawPayload,
            @RequestHeader(name = "x-paystack-signature", required = false) String signature) {
        return paystackWebhookService.processPaystackWebhook(rawPayload, signature);
    }
}
