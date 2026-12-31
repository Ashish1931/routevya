package com.busbooking.dto.payment;

import com.busbooking.entity.enums.BookingStatus;

public record PaymentStatusResponse(
        String bookingDisplayCode,
        BookingStatus bookingStatus,
        String dataMode,
        boolean isSample,
        boolean simulated,
        String notice,
        PaymentSummaryDto latestPayment
) {}
