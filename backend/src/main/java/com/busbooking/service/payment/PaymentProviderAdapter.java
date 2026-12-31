package com.busbooking.service.payment;

import java.time.Instant;
import java.util.Map;

/**
 * Provider-neutral payment gateway port.
 *
 * <p>Keeps Routevya's booking and confirmation logic decoupled from any specific
 * payment provider. No real payment gateway is integrated in Phase 3H.</p>
 */
public interface PaymentProviderAdapter {

    String providerCode();

    boolean isSimulated();

    ProviderOrderResult createPaymentOrder(PaymentOrderCommand command);

    ProviderPaymentSnapshot fetchPaymentStatus(String paymentRef, String providerOrderId);

    VerifiedWebhookEvent verifyAndParseWebhook(byte[] rawBody, Map<String, String> headers);

    enum ProviderEventType {
        PENDING,
        CAPTURED,
        FAILED,
        CANCELLED
    }

    record PaymentOrderCommand(
            String paymentRef,
            long amountPaise,
            String currency,
            String paymentMethodHint
    ) {}

    record ProviderOrderResult(
            String providerOrderId,
            String checkoutSessionToken,
            String notice
    ) {}

    record ProviderPaymentSnapshot(
            String paymentRef,
            String providerOrderId,
            String providerPaymentId,
            long amountPaise,
            String currency,
            ProviderEventType status,
            Instant occurredAtUtc
    ) {}

    record VerifiedWebhookEvent(
            String provider,
            String providerEventId,
            ProviderEventType eventType,
            String paymentRef,
            String providerOrderId,
            String providerPaymentId,
            long amountPaise,
            String currency,
            Instant occurredAtUtc
    ) {}
}
