package com.busbooking.repository.projection;

import com.busbooking.entity.enums.BookingStatus;
import com.busbooking.entity.enums.SeatAllocationStatus;
import java.time.Instant;

/**
 * Minimal read projection for seat availability evaluation.
 * Deliberately excludes passenger, contact, token, and display-code columns.
 */
public record SeatAllocationView(
        Long seatId,
        SeatAllocationStatus allocationStatus,
        BookingStatus bookingStatus,
        Instant expiresAtUtc
) {}
