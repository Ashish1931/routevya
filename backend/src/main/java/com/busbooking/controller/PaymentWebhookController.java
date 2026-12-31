package com.busbooking.controller;

import com.busbooking.service.payment.PaymentWebhookService;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Provider webhook ingress authenticated solely by raw-body cryptographic signature
 * and timestamp replay verification (no {@code X-Booking-Token} accepted or required).
 */
@RestController
@RequestMapping("/api/v1/payments/webhooks")
public class PaymentWebhookController {

    private final PaymentWebhookService webhookService;

    public PaymentWebhookController(PaymentWebhookService webhookService) {
        this.webhookService = webhookService;
    }

    @PostMapping("/{provider}")
    public ResponseEntity<Map<String, String>> receiveWebhook(
            @PathVariable String provider,
            @RequestBody byte[] rawBody,
            @RequestHeader Map<String, String> headers
    ) {
        webhookService.handleWebhook(provider, rawBody, headers);
        return ResponseEntity.ok(Map.of("status", "accepted"));
    }
}
