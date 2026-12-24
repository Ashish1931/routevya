package com.busbooking.dto;

import com.busbooking.entity.enums.SeatAllocationStatus;
import com.busbooking.entity.enums.SeatDeck;
import com.busbooking.entity.enums.SeatType;
import java.math.BigDecimal;

/**
 * Sanitized seat and passenger entry returned when retrieving an active booking draft.
 * Intentionally omits internal seat and passenger database IDs.
 */
public record BookingDraftDetailsSeatDto(
        String seatCode,
        SeatDeck deck,
        SeatType seatType,
        SeatAllocationStatus allocationStatus,
        String passengerName,
        BigDecimal fareInr
) {}
