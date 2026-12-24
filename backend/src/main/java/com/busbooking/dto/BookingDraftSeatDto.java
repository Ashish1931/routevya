package com.busbooking.dto;

import com.busbooking.entity.enums.SeatDeck;
import com.busbooking.entity.enums.SeatType;
import java.math.BigDecimal;

public record BookingDraftSeatDto(
        Long seatId,
        String seatCode,
        SeatDeck deck,
        SeatType seatType,
        String passengerName,
        BigDecimal fareInr
) {}
