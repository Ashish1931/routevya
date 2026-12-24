package com.busbooking.dto;

import com.busbooking.entity.enums.BookingStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Sanitized read-only representation of an active booking draft retrieved via
 * {@code X-Booking-Token}. Intentionally omits all internal database IDs, unmasked
 * contact details, the plaintext access token, and its stored hash.
 */
public record BookingDraftDetailsResponse(
        String displayCode,
        BookingStatus status,
        String dataMode,
        boolean isSample,
        LocalDate serviceDate,
        String displayTimezone,
        Instant departureAtUtc,
        Instant arrivalAtUtc,
        Instant createdAtUtc,
        Instant expiresAtUtc,
        long holdDurationSeconds,
        BigDecimal totalAmountInr,
        String contactEmailMasked,
        String contactPhoneMasked,
        List<BookingDraftDetailsSeatDto> seats,
        boolean confirmationRequired,
        String note
) {}
