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
        Instant bookingExpiresAtUtc,
        boolean isSample,
        boolean simulated,
        String notice
) {}
