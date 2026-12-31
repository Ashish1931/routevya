package com.busbooking.dto.payment;

import com.busbooking.entity.enums.PaymentStatus;
import java.math.BigDecimal;
import java.time.Instant;

public record PaymentInitiationResponse(
        String paymentRef,
        String bookingDisplayCode,
        String provider,
        String providerOrderId,
        PaymentStatus status,
        BigDecimal amountInr,
        String currency,
        String checkoutSession,
        String checkoutSessionStatus,
        Instant bookingExpiresAtUtc,
        boolean isSample,
        boolean simulated,
        String notice
) {
    public static final String SESSION_READY = "READY";
    public static final String SESSION_IN_PROGRESS = "IN_PROGRESS";
    public static final String SESSION_RECOVERY_REQUIRED = "RECOVERY_REQUIRED";
    public static final String SESSION_NOT_APPLICABLE = "NOT_APPLICABLE";
}
