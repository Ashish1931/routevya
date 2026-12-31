package com.busbooking.controller;

import com.busbooking.config.PaymentProperties;
import com.busbooking.exception.PayloadTooLargeException;
import com.busbooking.service.payment.PaymentWebhookService;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Provider webhook ingress authenticated solely by raw-body cryptographic signature
 * and timestamp replay verification (no {@code X-Booking-Token} accepted or required).
 *
 * <p>Enforces a bounded request-body read before signature verification or JSON parsing
 * so oversized payloads (with or without {@code Content-Length}) are rejected safely
 * with HTTP {@code 413 Payload Too Large}.</p>
 */
@RestController
@RequestMapping("/api/v1/payments/webhooks")
public class PaymentWebhookController {

    public static final String PAYLOAD_TOO_LARGE_CODE = "WEBHOOK_PAYLOAD_TOO_LARGE";
    public static final String PAYLOAD_TOO_LARGE_MESSAGE = "Webhook payload exceeds maximum allowed size.";

    private final PaymentWebhookService webhookService;
    private final PaymentProperties paymentProperties;

    public PaymentWebhookController(
            PaymentWebhookService webhookService,
            PaymentProperties paymentProperties
    ) {
        this.webhookService = webhookService;
        this.paymentProperties = paymentProperties;
    }

    @PostMapping("/{provider}")
    public ResponseEntity<Map<String, String>> receiveWebhook(
            @PathVariable String provider,
            @RequestHeader Map<String, String> headers,
            HttpServletRequest request
    ) throws IOException {
        int maxBytes = paymentProperties.maxWebhookBodyBytes();
        long contentLength = request.getContentLengthLong();
        if (contentLength > maxBytes) {
            throw new PayloadTooLargeException(PAYLOAD_TOO_LARGE_CODE, PAYLOAD_TOO_LARGE_MESSAGE);
        }

        byte[] rawBody = request.getInputStream().readNBytes(maxBytes + 1);
        if (rawBody.length > maxBytes) {
            throw new PayloadTooLargeException(PAYLOAD_TOO_LARGE_CODE, PAYLOAD_TOO_LARGE_MESSAGE);
        }

        webhookService.handleWebhook(provider, rawBody, headers);
        return ResponseEntity.ok(Map.of("status", "accepted"));
    }
}
