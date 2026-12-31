package com.busbooking.dto.payment;

import com.busbooking.entity.enums.PaymentStatus;
import java.math.BigDecimal;
import java.time.Instant;

public record PaymentSummaryDto(
        String paymentRef,
        String provider,
        PaymentStatus status,
        BigDecimal amountInr,
        String currency,
        String failureReason,
        Instant updatedAtUtc,
        Instant capturedAtUtc
) {}
