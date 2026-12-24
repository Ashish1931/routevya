package com.busbooking.dto;

import com.busbooking.entity.enums.BookingStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Response body for a newly created booking draft.
 * Intentionally omits sequential booking/passenger IDs, contact PII, and the plaintext
 * access token (returned once via the {@code X-Booking-Token} response header).
 */
public record BookingDraftResponse(
        String displayCode,
        BookingStatus status,
        String dataMode,
        boolean isSample,
        Long scheduleId,
        LocalDate serviceDate,
        String displayTimezone,
        Instant departureAtUtc,
        Instant arrivalAtUtc,
        BigDecimal totalAmountInr,
        Instant createdAtUtc,
        Instant expiresAtUtc,
        long holdDurationSeconds,
        List<BookingDraftSeatDto> seats,
        boolean confirmationRequired,
        String note
) {}
