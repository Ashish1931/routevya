package com.busbooking.service.payment;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;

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

    /**
     * Looks up an existing provider order and usable checkout context for a stable
     * merchant {@code paymentRef} without creating a new order.
     *
     * <p>Returns {@link Optional#empty()} when no order exists yet or when the provider
     * cannot recover the original checkout-session token.</p>
     */
    default Optional<ProviderOrderResult> findPaymentOrderByRef(String paymentRef) {
        return Optional.empty();
    }

    ProviderPaymentSnapshot fetchPaymentStatus(String paymentRef, String providerOrderId);

    VerifiedWebhookEvent verifyAndParseWebhook(byte[] rawBody, Map<String, String> headers);

    /**
     * Thrown ONLY when the provider definitively rejected order creation before
     * creating any remote order. Ambiguous errors (timeouts, connection drops)
     * MUST NOT throw this exception so the payment stays recoverable via {@code paymentRef}.
     */
    final class ProviderOrderRejectedException extends RuntimeException {
        public ProviderOrderRejectedException(String message) {
            super(message);
        }

        public ProviderOrderRejectedException(String message, Throwable cause) {
            super(message, cause);
        }
    }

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
